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
package cherry.mastersmith.role;

import cherry.mastersmith.common.error.ApiException;
import cherry.mastersmith.dsl.DslModel;
import cherry.mastersmith.target.TargetDatabase;

/** ログインしている人の、今の作業ロールで使えるもの（ROL-011）。要求ごとに作る。 */
public final class Access {

    /** 作業ロール */
    public record RoleRef(long id, String name) {}

    private final RoleRef role;
    private final DslModel model;
    private final Settings settings;
    private final TargetDatabase database;

    /** @param role ロールを持たなければ null @param model 適用中の DSL。無ければ null */
    Access(RoleRef role, DslModel model, Settings settings, TargetDatabase database) {
        this.role = role;
        this.model = model;
        this.settings = settings;
        this.database = database;
    }

    /** @return ロールを持たなければ null */
    public RoleRef role() {
        return role;
    }

    /** @return 適用中の DSL が無ければ null */
    public DslModel model() {
        return model;
    }

    Settings settings() {
        return settings;
    }

    public boolean canSee(String schema, String table) {
        return model != null
                && model.table(schema, table).isPresent()
                && settings.main(Scope.table(schema, table)).value().allows(MainLevel.READ);
    }

    /**
     * 見えるテーブル。無い場合と見えない場合を区別しない。
     *
     * @throws ApiException DSL を適用していない・テーブルが見えない・対象DB を設定していないとき
     */
    public TableAccess table(String schema, String table) {
        if (model == null) {
            throw ApiException.conflict("DSL_NOT_APPLIED");
        }
        if (schema == null || table == null || !canSee(schema, table)) {
            throw ApiException.notFound();
        }
        return TableAccess.of(
                schema,
                table,
                model.table(schema, table).orElseThrow(),
                settings,
                database.dialect(),
                database.isWritable());
    }
}
