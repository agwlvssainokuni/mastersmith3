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

import static org.assertj.core.api.Assertions.assertThat;

import cherry.mastersmith.support.ApiTest;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

/** ロール・割り当て・権限・作業ロール・メニュー（ROL-003・ROL-010〜032）。 */
class RoleAdminTest extends ApiTest {

    private static final String ROLES = "/api/admin/roles";
    private static final String DSL = resource("/dsl/valid-sample.yaml");

    private String admin;
    private String taro;
    private long taroId;

    @BeforeEach
    void setUp() {
        createUser("admin@example.com", true);
        taroId = createUser("taro@example.com", false).getId();
        admin = tokenOf("admin@example.com");
        taro = tokenOf("taro@example.com");
    }

    private int createRole(String name) {
        assertThat(post(ROLES, admin, Map.of("name", name))).hasStatus(201);
        return this.<List<Integer>>read(get(ROLES, admin), "$[?(@.name == '" + name + "')].id")
                .getFirst();
    }

    private void assign(int role, long... userIds) {
        assertThat(post(
                        ROLES + "/" + role + "/assignments",
                        admin,
                        Map.of("userIds", Arrays.stream(userIds).boxed().toList())))
                .hasStatus(204);
    }

    /** @param paths {@code スキーマ/テーブル/カラム} の形 */
    private MvcTestResult change(int role, String field, String value, String... paths) {
        Map<String, Object> body = new HashMap<>();
        body.put(
                "scopes",
                Arrays.stream(paths)
                        .map(path -> {
                            String[] names = path.split("/");
                            Map<String, String> scope = new HashMap<>();
                            scope.put("schema", names[0]);
                            scope.put("table", names.length > 1 ? names[1] : null);
                            scope.put("column", names.length > 2 ? names[2] : null);
                            return scope;
                        })
                        .toList());
        body.put("field", field);
        body.put("value", value);
        return put(ROLES + "/" + role + "/permissions", admin, body);
    }

    private Object workRole() {
        return value(get("/api/me/work-role", taro), "$.current.name");
    }

    @Test
    void 割り当ててあるロールは消せず_消すと権限と選択も消える() {
        applyDsl(admin, DSL);
        int first = createRole("営業");
        int second = createRole("経理");
        assertThat(value(post(ROLES, admin, Map.of("name", "経理")), "$.fieldErrors[0].reason"))
                .isEqualTo("DUPLICATE");
        assign(first, taroId);
        assign(second, taroId, taroId);
        change(second, "MAIN", "READ", "sales");
        assertThat(put("/api/me/work-role", taro, Map.of("roleId", second))).hasStatus(204);
        assertThat(value(get(ROLES, admin), "$[*].users")).isEqualTo(List.of(1, 1));

        MvcTestResult result = delete(ROLES + "/" + second, admin);
        assertThat(result).hasStatus(409);
        assertThat(List.of(value(result, "$.reason"), value(result, "$.users"), value(result, "$.groups")))
                .isEqualTo(List.of("IN_USE", 1, 0));

        assertThat(delete(ROLES + "/" + second + "/assignments/USER/" + taroId, admin))
                .hasStatus(204);
        // 選んだロールを外されたら、残りのうち最も古いもの。割り当てが戻れば、元の選択に戻る
        assertThat(workRole()).isEqualTo("営業");
        assign(second, taroId);
        assertThat(workRole()).isEqualTo("経理");
        delete(ROLES + "/" + second + "/assignments/USER/" + taroId, admin);

        assertThat(delete(ROLES + "/" + second, admin)).hasStatus(204);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM role_permissions", Integer.class))
                .isZero();
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM work_roles", Integer.class))
                .isZero();
        assertThat(audits())
                .endsWith(
                        "ROLE_DELETED:FAILURE:IN_USE",
                        "ROLE_UNASSIGNED:SUCCESS",
                        "ROLE_ASSIGNED:SUCCESS",
                        "ROLE_UNASSIGNED:SUCCESS",
                        "ROLE_DELETED:SUCCESS");
    }

    @Test
    void 直接とグループの両方から来たロールは_どちらから来たかも分かる() {
        int role = createRole("営業");
        int other = createRole("経理");
        post("/api/admin/groups", admin, Map.of("name", "東京"));
        int group = read(get("/api/admin/groups", admin), "$[0].id");
        post("/api/admin/groups/" + group + "/members", admin, Map.of("userIds", List.of(taroId)));
        assertThat(post(
                        ROLES + "/" + role + "/assignments",
                        admin,
                        Map.of("userIds", List.of(taroId), "groupIds", List.of(group))))
                .hasStatus(204);
        post(ROLES + "/" + other + "/assignments", admin, Map.of("groupIds", List.of(group)));

        MvcTestResult held = get("/api/admin/users/" + taroId + "/roles", admin);
        assertThat(value(held, "$[*].name")).isEqualTo(List.of("営業", "経理"));
        assertThat(value(held, "$[*].direct")).isEqualTo(List.of(true, false));
        assertThat(value(held, "$[*].groups[*]")).isEqualTo(List.of("東京", "東京"));
        MvcTestResult assignments = get(ROLES + "/" + role + "/assignments", admin);
        assertThat(value(assignments, "$.users[*].email")).isEqualTo(List.of("taro@example.com"));
        assertThat(value(assignments, "$.groups[*].name")).isEqualTo(List.of("東京"));
        assertThat(value(assignments, "$.viaGroups[*].user.email")).isEqualTo(List.of("taro@example.com"));
        assertThat(value(assignments, "$.viaGroups[*].groups[*]")).isEqualTo(List.of("東京"));
        assertThat(value(get("/api/admin/groups", admin), "$[0].roles")).isEqualTo(List.of("営業", "経理"));
        assertThat(value(delete("/api/admin/groups/" + group, admin), "$.roles"))
                .isEqualTo(2);

        assertThat(post(ROLES + "/" + role + "/assignments", admin, Map.of("groupIds", List.of(999_999))))
                .hasStatus(400);
        assertThat(post(ROLES + "/" + role + "/assignments", admin, Map.of())).hasStatus(400);
    }

    @Test
    void 権限は_下の階層の設定が優先し_ロールを足し合わせない() {
        applyDsl(admin, DSL);
        int reader = createRole("R1");
        int editor = createRole("R2");
        assign(reader, taroId);
        assign(editor, taroId);
        assertThat(change(reader, "MAIN", "READ", "sales")).hasStatus(204);
        assertThat(change(editor, "MAIN", "FULL", "sales")).hasStatus(204);
        assertThat(change(editor, "MAIN", "NONE", "sales/dept_mst/dept_code")).hasStatus(204);
        assertThat(change(editor, "CREATE", "ALLOW", "sales")).hasStatus(204);
        assertThat(change(editor, "CREATE", "DENY", "sales/dept_mst")).hasStatus(204);

        MvcTestResult tree = get(ROLES + "/" + editor + "/permissions", admin);
        String dept = "$[0].tables[?(@.name == 'dept_mst')]";
        assertThat(value(tree, "$[0].main")).isEqualTo("FULL");
        assertThat(value(tree, dept + ".main")).isEqualTo(Arrays.asList((Object) null));
        assertThat(value(tree, dept + ".effective.value")).isEqualTo(List.of("FULL"));
        assertThat(value(tree, dept + ".effective.level")).isEqualTo(List.of("SCHEMA"));
        assertThat(value(tree, dept + ".effectiveCreate.value")).isEqualTo(List.of("DENY"));
        assertThat(value(tree, dept + ".effectiveDelete.value")).isEqualTo(List.of("DENY"));
        assertThat(value(tree, dept + ".columns[0].effective.value")).isEqualTo(List.of("NONE"));

        assertThat(workRole()).isEqualTo("R1");
        String mine = "$.schemas[0].tables[?(@.name == 'dept_mst')]";
        MvcTestResult permissions = get("/api/me/permissions", taro);
        assertThat(value(permissions, mine + ".main")).isEqualTo(List.of("READ"));
        put("/api/me/work-role", taro, Map.of("roleId", editor));
        permissions = get("/api/me/permissions", taro);
        assertThat(value(permissions, mine + ".main")).isEqualTo(List.of("FULL"));
        assertThat(value(permissions, mine + ".create")).isEqualTo(List.of(false));
        assertThat(value(permissions, mine + ".columns[0].main")).isEqualTo(List.of("NONE"));
        // 管理者でも、ロールが無ければ何も見えない
        assertThat(value(get("/api/me/permissions", admin), "$.role")).isNull();
        assertThat(value(get("/api/me/permissions", admin), "$.schemas")).isEqualTo(List.of());
    }

    @Test
    void まとめた変更は_全部か無しか() {
        applyDsl(admin, DSL);
        int role = createRole("営業");
        assertThat(change(role, "MAIN", "READ", "sales/dept_mst", "sales/nope")).hasStatus(404);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM role_permissions", Integer.class))
                .isZero();
        assertThat(change(role, "CREATE", "ALLOW", "sales/dept_mst/dept_code")).hasStatus(400);
        assertThat(change(role, "MAIN", "WRITE", "sales")).hasStatus(400);
        assertThat(change(role, "MAIN", "READ")).hasStatus(400);

        assertThat(change(role, "MAIN", "READ", "sales/dept_mst", "sales/emp_mst"))
                .hasStatus(204);
        assertThat(change(role, "MAIN", "FULL", "sales/dept_mst")).hasStatus(204);
        assertThat(auditEvents().getLast().getDetail())
                .isEqualTo("{\"scope\":\"sales.dept_mst\",\"field\":\"MAIN\",\"before\":\"READ\",\"after\":\"FULL\"}");
        // すべて未設定に戻した設定は、行ごと消える
        assertThat(change(role, "MAIN", null, "sales/dept_mst", "sales/emp_mst"))
                .hasStatus(204);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM role_permissions", Integer.class))
                .isZero();
    }

    @Test
    void DSL_から消えた対象の権限は_対象なしになり_選んで消せる() {
        applyDsl(admin, DSL);
        int role = createRole("営業");
        assign(role, taroId);
        change(role, "MAIN", "READ", "sales/emp_view", "sales/dept_mst");
        assertThat(body(get(ROLES + "/orphans", admin))).isEqualTo("[]");

        applyDsl(admin, withoutView());
        MvcTestResult orphans = get(ROLES + "/orphans", admin);
        assertThat(value(orphans, "$[*].scope")).isEqualTo(List.of("sales.emp_view"));
        assertThat(value(orphans, "$[0].role")).isEqualTo("営業");
        int orphan = read(orphans, "$[0].id");

        // 同じ名前が DSL に戻ると、また効く。戻った設定は消さない
        applyDsl(admin, DSL);
        assertThat(post(ROLES + "/orphans/delete", admin, Map.of("ids", List.of(orphan))))
                .hasStatus(204);
        assertThat(value(get("/api/me/permissions", taro), "$.schemas[0].tables[?(@.name == 'emp_view')].main"))
                .isEqualTo(List.of("READ"));
        applyDsl(admin, withoutView());
        post(ROLES + "/orphans/delete", admin, Map.of("ids", List.of(orphan)));
        assertThat(body(get(ROLES + "/orphans", admin))).isEqualTo("[]");
        assertThat(audits()).endsWith("ROLE_PERMISSION_CHANGED:SUCCESS");
    }

    private static String withoutView() {
        return DSL.replace("emp_view", "emp_view2");
    }

    @Test
    void 作業ロールは_持っているものからだけ選べる() {
        int first = createRole("営業");
        int second = createRole("経理");
        assertThat(value(get("/api/me/work-role", taro), "$.current")).isNull();
        assign(second, taroId);
        assertThat(workRole()).isEqualTo("経理");
        assign(first, taroId);
        assertThat(workRole()).isEqualTo("営業");
        assertThat(value(get("/api/me/work-role", taro), "$.roles[*].name")).isEqualTo(List.of("営業", "経理"));

        assertThat(put("/api/me/work-role", taro, Map.of("roleId", second))).hasStatus(204);
        int count = audits().size();
        put("/api/me/work-role", taro, Map.of("roleId", second));
        assertThat(audits()).hasSize(count).endsWith("WORK_ROLE_SWITCHED:SUCCESS");
        assertThat(auditEvents().getLast().getDetail()).isEqualTo("{\"before\":\"営業\",\"after\":\"経理\"}");

        MvcTestResult result = put("/api/me/work-role", taro, Map.of("roleId", createRole("人事")));
        assertThat(result).hasStatus(409);
        assertThat(value(result, "$.reason")).isEqualTo("ROLE_NOT_ASSIGNED");
        assertThat(put("/api/me/work-role", taro, Map.of())).hasStatus(400);
    }

    @Test
    void メニューは_見えるものだけになる() {
        assertThat(value(get("/api/me/navigation", taro), "$.reason")).isEqualTo("NOT_CONFIGURED");
        applyDsl(admin, DSL);
        assertThat(value(get("/api/me/navigation", taro), "$.reason")).isEqualTo("NOTHING_VISIBLE");
        int role = createRole("営業");
        assign(role, taroId);
        change(role, "MAIN", "READ", "sales/emp_mst");

        MvcTestResult menu = get("/api/me/navigation", taro);
        assertThat(value(menu, "$.reason")).isNull();
        assertThat(value(menu, "$.items[*].table")).isEqualTo(Arrays.asList((Object) null));
        assertThat(value(menu, "$.items[0].items[0].items[*].table.name")).isEqualTo(List.of("emp_mst"));
        assertThat(value(menu, "$.items[0].items[0].items[0].items")).isEqualTo(List.of());

        change(role, "MAIN", "READ", "sales");
        menu = get("/api/me/navigation", taro);
        assertThat(value(menu, "$..table.name")).isEqualTo(List.of("dept_mst", "emp_mst", "emp_view"));
        assertThat(this.<List<String>>read(menu, "$..icon")).contains("folder", "table", "view");
    }

    @Test
    void 管理者でなければ使えない() {
        assertThat(get(ROLES, taro)).hasStatus(403);
        assertThat(get("/api/admin/users/" + taroId + "/roles", taro)).hasStatus(403);
    }
}
