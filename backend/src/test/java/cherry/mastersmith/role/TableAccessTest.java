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

import static cherry.mastersmith.role.Denial.HIDDEN_BY_DSL;
import static cherry.mastersmith.role.Denial.NO_PERMISSION;
import static cherry.mastersmith.role.Denial.NO_PRIMARY_KEY;
import static cherry.mastersmith.role.Denial.PRIMARY_KEY;
import static cherry.mastersmith.role.Denial.PRIMARY_KEY_NOT_COMPARABLE;
import static cherry.mastersmith.role.Denial.PRIMARY_KEY_NOT_READABLE;
import static cherry.mastersmith.role.Denial.UNSUPPORTED_TYPE;
import static cherry.mastersmith.role.Denial.VIEW;
import static cherry.mastersmith.role.Denial.WRITE_NOT_CONFIGURED;
import static org.assertj.core.api.Assertions.assertThat;

import cherry.mastersmith.dsl.DslModel;
import cherry.mastersmith.target.Product;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/** できることと、できない理由（ROL-012）。 */
class TableAccessTest {

    private static DslModel.Column column(String type, boolean shown) {
        return new DslModel.Column(
                null,
                new DslModel.DbType(type, null, null, null, true),
                DslModel.FormPart.TEXT,
                null,
                null,
                new DslModel.Detail(shown),
                List.of(),
                null);
    }

    private static DslModel.Table table(boolean view, String... primaryKey) {
        return new DslModel.Table(
                null,
                view,
                List.of(primaryKey),
                List.of(),
                Map.of(
                        "id", column("int4", true),
                        "name", column("varchar", true),
                        "hidden", column("varchar", false),
                        "json", column("jsonb", true),
                        "doc", column("json", true)));
    }

    private static TableAccess access(DslModel.Table table, boolean writable, Object... scopesAndSettings) {
        Map<Scope, Setting> settings = new HashMap<>();
        settings.put(Scope.schema("s"), new Setting(MainLevel.FULL, true, true));
        for (int i = 0; i < scopesAndSettings.length; i += 2) {
            settings.put((Scope) scopesAndSettings[i], (Setting) scopesAndSettings[i + 1]);
        }
        return TableAccess.of("s", "t", table, new Settings(settings), Product.POSTGRESQL.dialect(), writable);
    }

    private static Denial update(TableAccess access, String column) {
        return access.column(column).orElseThrow().update();
    }

    private static Denial create(TableAccess access, String column) {
        return access.column(column).orElseThrow().create();
    }

    @Test
    void すべて許されたテーブル() {
        TableAccess access = access(table(false, "id"), true);
        assertThat(access.open()).isNull();
        assertThat(access.create()).isNull();
        assertThat(access.update()).isNull();
        assertThat(access.delete()).isNull();
        assertThat(update(access, "id")).isEqualTo(PRIMARY_KEY);
        assertThat(create(access, "id")).isNull();
        assertThat(update(access, "name")).isNull();
        assertThat(update(access, "hidden")).isEqualTo(HIDDEN_BY_DSL);
        assertThat(create(access, "hidden")).isEqualTo(HIDDEN_BY_DSL);
        assertThat(update(access, "json")).isEqualTo(UNSUPPORTED_TYPE);
        assertThat(access.primaryKey()).extracting(ColumnAccess::name).containsExactly("id");
    }

    @Test
    void ビューと_主キーの無いテーブル() {
        TableAccess view = access(table(true, "id"), true);
        // 主キーが分かっているビューは、1行を開けるが、書けない
        assertThat(view.open()).isNull();
        assertThat(List.of(view.create(), view.update(), view.delete())).containsOnly(VIEW);

        TableAccess noKey = access(table(false), true);
        assertThat(List.of(noKey.open(), noKey.update(), noKey.delete())).containsOnly(NO_PRIMARY_KEY);
        assertThat(noKey.create()).isNull();
        assertThat(update(noKey, "name")).isEqualTo(NO_PRIMARY_KEY);
        assertThat(create(noKey, "name")).isNull();
    }

    @Test
    void 主キーを読めない_比べられない() {
        TableAccess unreadable =
                access(table(false, "id"), true, new Scope("s", "t", "id"), new Setting(MainLevel.NONE, null, null));
        assertThat(unreadable.open()).isEqualTo(PRIMARY_KEY_NOT_READABLE);
        assertThat(unreadable.column("id")).isEmpty();
        assertThat(update(unreadable, "name")).isEqualTo(PRIMARY_KEY_NOT_READABLE);
        assertThat(access(table(false, "doc"), true).open()).isEqualTo(PRIMARY_KEY_NOT_COMPARABLE);
        // 入力できない型でも、値の一致で比べられれば行を指せる
        assertThat(access(table(false, "json"), true).open()).isNull();
    }

    @Test
    void 権限が足りない_書き込みを設定していない() {
        TableAccess reader =
                access(table(false, "id"), true, Scope.table("s", "t"), new Setting(MainLevel.READ, false, false));
        assertThat(List.of(reader.create(), reader.delete(), update(reader, "name")))
                .containsOnly(NO_PERMISSION);
        assertThat(reader.open()).isNull();

        TableAccess readOnly = access(table(false, "id"), false);
        assertThat(List.of(readOnly.create(), readOnly.update(), readOnly.delete(), update(readOnly, "name")))
                .containsOnly(WRITE_NOT_CONFIGURED);
    }
}
