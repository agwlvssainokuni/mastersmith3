/*
 * Copyright 2026 agwlvssainokuni
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package cherry.mastersmith.target;

import cherry.mastersmith.common.config.AppProperties;
import cherry.mastersmith.common.error.ApiException;
import cherry.mastersmith.common.error.ErrorCode;
import cherry.mastersmith.target.dialect.Dialect;
import com.zaxxer.hikari.HikariConfig;
import com.zaxxer.hikari.HikariDataSource;
import com.zaxxer.hikari.pool.HikariPool;
import io.micrometer.core.instrument.MeterRegistry;
import jakarta.annotation.PreDestroy;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.sql.SQLTransientConnectionException;
import java.time.Duration;
import org.springframework.stereotype.Component;

/**
 * 対象DB への接続（REC-050）。接続先は環境変数で決まる1つだけ。
 *
 * <p>読み取りと書き込みで利用者とプールを分け、どちらも初めて使うときに作る。
 */
@Component
public class TargetDatabase {

    private static final long BORROW_TIMEOUT_MS = 5_000;

    @FunctionalInterface
    public interface Work<T> {
        T run(Connection connection) throws SQLException;
    }

    private final AppProperties.Target properties;
    private final SqlObservations observations;
    private final MeterRegistry meters;
    private HikariDataSource readPool;
    private HikariDataSource writePool;

    TargetDatabase(AppProperties properties, SqlObservations observations, MeterRegistry meters) {
        this.properties = properties.target();
        this.observations = observations;
        this.meters = meters;
    }

    public boolean isConfigured() {
        return properties.configured();
    }

    public boolean isWritable() {
        return properties.writable();
    }

    /** @throws ApiException 対象DB を設定していないとき */
    public Product product() {
        requireConfigured();
        return Product.of(properties.type());
    }

    public Dialect dialect() {
        return product().dialect();
    }

    /** 設定のスキーマの名前。MySQL と MariaDB では、データベースの名前 */
    public String schema() {
        requireConfigured();
        return properties.schema();
    }

    public Duration statementTimeout() {
        return properties.statementTimeout();
    }

    private void requireConfigured() {
        if (!isConfigured()) {
            throw new ApiException(ErrorCode.TARGET_DB_NOT_CONFIGURED);
        }
    }

    /**
     * 読み取りの利用者で、書き込みのできないトランザクションの中で読む。
     *
     * @throws ApiException 設定が無いか、つながらないとき。SQL の失敗は {@link SQLException} のまま渡す
     */
    public <T> T read(Work<T> work) throws SQLException {
        requireConfigured();
        return inTransaction(readPool(), connection -> dialect().beginReadOnly(connection), connection -> {
            dialect().limitTime(connection, statementTimeout());
            return work.run(connection);
        });
    }

    /** 書き込みの利用者で、トランザクションの中で処理し、最後は必ず取り消す。確定するときは、work の中で確定しておく。 */
    public <T> T write(Work<T> work) throws SQLException {
        requireConfigured();
        if (!isWritable()) {
            throw new IllegalStateException("書き込みの利用者を設定していません");
        }
        return inTransaction(writePool(), connection -> connection.setAutoCommit(false), work);
    }

    /** 時間の上限を付けた文 */
    public PreparedStatement prepare(Connection connection, String sql) throws SQLException {
        PreparedStatement statement = connection.prepareStatement(sql);
        limit(statement);
        return statement;
    }

    public void limit(PreparedStatement statement) throws SQLException {
        statement.setQueryTimeout((int) statementTimeout().toSeconds());
    }

    @FunctionalInterface
    private interface Begin {
        void run(Connection connection) throws SQLException;
    }

    private <T> T inTransaction(HikariDataSource pool, Begin begin, Work<T> work) throws SQLException {
        try (Connection borrowed = borrow(pool)) {
            Exception failure = null;
            try {
                begin.run(borrowed);
                return work.run(observations.observe(borrowed, product()));
            } catch (SQLException | RuntimeException e) {
                failure = e;
                throw e;
            } finally {
                finish(pool, borrowed, failure);
            }
        }
    }

    /** 後始末の失敗で、元の失敗を隠さない。後始末のできなかった接続は、プールに戻さずに捨てる。 */
    private static void finish(HikariDataSource pool, Connection connection, Exception failure) throws SQLException {
        try {
            connection.rollback();
            connection.setAutoCommit(true);
            connection.setReadOnly(false);
        } catch (SQLException e) {
            pool.evictConnection(connection);
            if (failure == null) {
                throw e;
            }
            failure.addSuppressed(e);
        }
    }

    private static Connection borrow(HikariDataSource pool) throws SQLException {
        try {
            return pool.getConnection();
        } catch (SQLTransientConnectionException | HikariPool.PoolInitializationException e) {
            throw new ApiException(ErrorCode.TARGET_DB_UNAVAILABLE, e);
        }
    }

    private synchronized HikariDataSource readPool() {
        if (readPool == null) {
            readPool = open("target-read", properties.username(), properties.password(), properties.poolSize());
        }
        return readPool;
    }

    private synchronized HikariDataSource writePool() {
        if (writePool == null) {
            writePool = open(
                    "target-write", properties.writeUsername(), properties.writePassword(), properties.writePoolSize());
        }
        return writePool;
    }

    private HikariDataSource open(String name, String username, String password, int size) {
        Dialect dialect = dialect();
        HikariConfig config = new HikariConfig();
        config.setPoolName(name);
        config.setJdbcUrl(dialect.jdbcUrl(properties.host(), properties.port(), properties.database()));
        for (String parameter : properties.parameters()) {
            String[] pair = parameter.split("=", 2);
            config.addDataSourceProperty(pair[0], pair[1]);
        }
        dialect.fixedParameters().forEach(config::addDataSourceProperty);
        config.setUsername(username);
        config.setPassword(password);
        config.setConnectionInitSql(dialect.initialSql());
        config.setMaximumPoolSize(size);
        config.setMinimumIdle(0);
        config.setIdleTimeout(60_000);
        config.setConnectionTimeout(BORROW_TIMEOUT_MS);
        // 使っている本数や待ちの数を、指標にする
        config.setMetricRegistry(meters);
        // 作るときにはつながない。つながらないことは、借りるときに分かる
        config.setInitializationFailTimeout(-1);
        return new HikariDataSource(config);
    }

    @PreDestroy
    synchronized void close() {
        if (readPool != null) {
            readPool.close();
        }
        if (writePool != null) {
            writePool.close();
        }
    }
}
