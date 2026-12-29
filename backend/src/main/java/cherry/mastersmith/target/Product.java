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

import cherry.mastersmith.target.dialect.Dialect;
import cherry.mastersmith.target.dialect.MariaDbDialect;
import cherry.mastersmith.target.dialect.MySqlDialect;
import cherry.mastersmith.target.dialect.PostgreSqlDialect;
import java.util.Locale;

/** 対象DB の種類。 */
public enum Product {
    MYSQL(new MySqlDialect()),
    MARIADB(new MariaDbDialect()),
    POSTGRESQL(new PostgreSqlDialect());

    private final Dialect dialect;

    Product(Dialect dialect) {
        this.dialect = dialect;
    }

    public Dialect dialect() {
        return dialect;
    }

    /** 設定（{@code MS_TARGET_TYPE}）に書く名前から決める。 */
    static Product of(String type) {
        return valueOf(type.toUpperCase(Locale.ROOT));
    }
}
