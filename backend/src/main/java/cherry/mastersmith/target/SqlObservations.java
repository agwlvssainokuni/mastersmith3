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

import io.micrometer.common.KeyValue;
import io.micrometer.observation.Observation;
import io.micrometer.observation.ObservationRegistry;
import java.lang.reflect.InvocationHandler;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.Locale;
import org.springframework.stereotype.Component;

/**
 * 対象DB で実行した SQL を、トレースと指標に残す（PLT-032）。
 *
 * <p>例外の文言には行の値が入っていることがあるため、残さない。SQL は、値をすべてパラメーターで渡しているため、そのまま残せる。
 */
@Component
class SqlObservations {

    static final String NAME = "ms.target.sql";

    private static final int MAX_SQL = 2_000;

    private final ObservationRegistry registry;

    SqlObservations(ObservationRegistry registry) {
        this.registry = registry;
    }

    /** 作った文の実行を、記録するようにした接続 */
    Connection observe(Connection connection, Product type) {
        return proxy(Connection.class, (_, method, arguments) -> {
            Object result;
            try {
                result = invoke(connection, method, arguments);
            } catch (SQLException e) {
                if (!method.getName().equals("prepareStatement")) {
                    throw e;
                }
                // 書き方の誤りを、用意する時点で断る DB もある
                return run(type, (String) arguments[0], () -> {
                    throw e;
                });
            }
            if (result instanceof PreparedStatement statement) {
                return statement(PreparedStatement.class, statement, type, (String) arguments[0]);
            }
            return result instanceof Statement statement ? statement(Statement.class, statement, type, null) : result;
        });
    }

    private <S extends Statement> S statement(Class<S> kind, S statement, Product type, String prepared) {
        return proxy(kind, (_, method, arguments) -> {
            if (!method.getName().startsWith("execute")) {
                return invoke(statement, method, arguments);
            }
            String sql =
                    arguments != null && arguments.length > 0 && arguments[0] instanceof String text ? text : prepared;
            return run(type, sql, () -> invoke(statement, method, arguments));
        });
    }

    private interface Execution {
        Object run() throws Throwable;
    }

    private Object run(Product type, String sql, Execution execution) throws Throwable {
        String shown = sql == null ? "" : sql.length() <= MAX_SQL ? sql : sql.substring(0, MAX_SQL) + "…";
        Observation observation = Observation.createNotStarted(NAME, registry)
                .contextualName(shown.strip().split("\\s", 2)[0].toUpperCase(Locale.ROOT) + " "
                        + type.name().toLowerCase(Locale.ROOT))
                .lowCardinalityKeyValue(
                        KeyValue.of("db.system.name", type.name().toLowerCase(Locale.ROOT)))
                .highCardinalityKeyValue(KeyValue.of("db.query.text", shown))
                .start();
        try (Observation.Scope _ = observation.openScope()) {
            return execution.run();
        } catch (SQLException e) {
            observation.error(new SqlFailure(e));
            throw e;
        } finally {
            observation.stop();
        }
    }

    /** 文言の代わりに、番号だけを持つ例外 */
    private static final class SqlFailure extends Exception {

        private SqlFailure(SQLException e) {
            super("SQLState " + e.getSQLState() + " (" + e.getErrorCode() + ")", null, false, false);
        }
    }

    private static Object invoke(Object target, Method method, Object[] arguments) throws Throwable {
        try {
            return method.invoke(target, arguments);
        } catch (InvocationTargetException e) {
            throw e.getCause();
        }
    }

    private static <T> T proxy(Class<T> type, InvocationHandler handler) {
        return type.cast(
                Proxy.newProxyInstance(SqlObservations.class.getClassLoader(), new Class<?>[] {type}, handler));
    }
}
