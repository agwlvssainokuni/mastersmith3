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
package cherry.mastersmith.target.dialect;

import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.Duration;
import java.util.Map;
import java.util.Set;

public class MariaDbDialect extends MySqlDialect {

    @Override
    public String jdbcUrl(String host, int port, String database) {
        return "jdbc:mariadb://" + host + ":" + port + "/" + database;
    }

    /** 先頭に付いている、接続の番号を除く。 */
    @Override
    public String errorMessage(SQLException e) {
        return String.valueOf(e.getMessage()).replaceFirst("^\\(conn=[0-9]+\\) ", "");
    }

    /** MariaDB では、名前も単位（秒）も違う。 */
    @Override
    public void limitTime(Connection connection, Duration limit) throws SQLException {
        try (Statement statement = connection.createStatement()) {
            statement.execute("SET SESSION max_statement_time = " + limit.toMillis() / 1000.0);
        }
    }

    /** MariaDB のドライバーは、負の数を受け付けず、行の数で指定する。 */
    @Override
    public int streamingFetchSize() {
        return 500;
    }

    /** MariaDB の {@code json} は {@code longtext} の別名で、値の一致で比べられる。 */
    @Override
    public Set<String> incomparableTypes() {
        return Set.of();
    }

    @Override
    public Map<String, String> fixedParameters() {
        return Map.of(
                "connectTimeout", "5000",
                "connectionTimeZone", "UTC",
                "forceConnectionTimeZoneToSession", "true",
                "allowLocalInfile", "false",
                "allowMultiQueries", "false",
                "useAffectedRows", "false",
                "yearIsDateType", "false");
    }
}
