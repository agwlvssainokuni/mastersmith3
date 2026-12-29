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
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

/** グループの管理（ROL-001・ROL-002）。 */
class GroupAdminTest extends ApiTest {

    private static final String GROUPS = "/api/admin/groups";

    private String admin;
    private long hanakoId;

    @BeforeEach
    void setUp() {
        createUser("admin@example.com", true);
        hanakoId = createUser("hanako@example.com", false).getId();
        admin = tokenOf("admin@example.com");
    }

    private int createGroup(String name) {
        assertThat(post(GROUPS, admin, Map.of("name", name))).hasStatus(201);
        return this.<List<Integer>>read(get(GROUPS, admin), "$[?(@.name == '" + name.strip() + "')].id")
                .getFirst();
    }

    @Test
    void 作る_名前を変える_重複は断る() {
        int id = createGroup("\u3000Sales ");
        createGroup("経理");

        MvcTestResult duplicated = post(GROUPS, admin, Map.of("name", "SALES"));
        assertThat(duplicated).hasStatus(400);
        assertThat(value(duplicated, "$.fieldErrors[0].reason")).isEqualTo("DUPLICATE");
        assertThat(put(GROUPS + "/" + id, admin, Map.of("name", "経理"))).hasStatus(400);

        // 自分の名前の、大文字と小文字だけを変えられる
        assertThat(put(GROUPS + "/" + id, admin, Map.of("name", "sales"))).hasStatus(204);
        assertThat(value(get(GROUPS, admin), "$[*].name")).isEqualTo(List.of("sales", "経理"));
        assertThat(auditEvents().getLast().getDetail()).isEqualTo("{\"before\":\"Sales\",\"after\":\"sales\"}");
        assertThat(get(GROUPS, tokenOf("hanako@example.com"))).hasStatus(403);
    }

    @ParameterizedTest
    @CsvSource({"'　 ', REQUIRED", "'a\tb', INVALID_CHARACTER", "'\u200B', INVALID_CHARACTER"})
    void 使えない名前(String name, String reason) {
        assertThat(value(post(GROUPS, admin, Map.of("name", name)), "$.fieldErrors[0].reason"))
                .isEqualTo(reason);
    }

    @Test
    void 名前の長さは_文字で数える() {
        createGroup("😀".repeat(64));
        assertThat(value(post(GROUPS, admin, Map.of("name", "😀".repeat(65))), "$.fieldErrors[0].reason"))
                .isEqualTo("TOO_LONG");
    }

    @Test
    void 使われている間は消せない() {
        int id = createGroup("営業");
        String members = GROUPS + "/" + id + "/members";
        assertThat(post(members, admin, Map.of("userIds", List.of(hanakoId, hanakoId))))
                .hasStatus(204);
        assertThat(value(get(members, admin), "$[*].email")).isEqualTo(List.of("hanako@example.com"));
        assertThat(value(get(GROUPS, admin), "$[0].members")).isEqualTo(1);

        MvcTestResult result = delete(GROUPS + "/" + id, admin);
        assertThat(result).hasStatus(409);
        assertThat(value(result, "$.reason")).isEqualTo("IN_USE");
        assertThat(value(result, "$.members")).isEqualTo(1);

        assertThat(delete(members + "/" + hanakoId, admin)).hasStatus(204);
        assertThat(delete(members + "/" + hanakoId, admin)).hasStatus(404);
        assertThat(delete(GROUPS + "/" + id, admin)).hasStatus(204);
        assertThat(delete(GROUPS + "/" + id, admin)).hasStatus(404);
        assertThat(audits())
                .endsWith(
                        "GROUP_MEMBER_ADDED:SUCCESS",
                        "GROUP_DELETED:FAILURE:IN_USE",
                        "GROUP_MEMBER_REMOVED:SUCCESS",
                        "GROUP_DELETED:SUCCESS");
    }

    @Test
    void 知らない利用者は_入れられない() {
        String members = GROUPS + "/" + createGroup("営業") + "/members";
        assertThat(post(members, admin, Map.of("userIds", List.of(hanakoId, 999_999))))
                .hasStatus(400);
        assertThat(post(members, admin, Map.of("userIds", List.of()))).hasStatus(400);
        assertThat(body(get(members, admin))).isEqualTo("[]");
    }
}
