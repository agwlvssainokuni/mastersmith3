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
package cherry.mastersmith.record;

import cherry.mastersmith.role.Access;
import cherry.mastersmith.role.AccessService;
import cherry.mastersmith.target.TargetDatabase;
import org.springframework.stereotype.Component;

/** 作業ロールで使えるテーブル。業務データの API は、必ずここを通す。 */
@Component
class RecordTables {

    private final AccessService accessService;
    private final TargetDatabase database;

    RecordTables(AccessService accessService, TargetDatabase database) {
        this.accessService = accessService;
        this.database = database;
    }

    /** 無い場合と見えない場合を区別せず、404 にする。 */
    RecordTable require(long userId, String schema, String table) {
        Access access = accessService.of(userId);
        // DSL・権限・設定の順に確かめる。見えない名前に、対象DB の設定の有無で違う答えを返さない
        access.table(schema, table);
        return RecordTable.of(access, schema, table, database.dialect());
    }
}
