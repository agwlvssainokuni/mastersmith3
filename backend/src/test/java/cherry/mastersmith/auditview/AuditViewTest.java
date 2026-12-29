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
package cherry.mastersmith.auditview;

import static org.assertj.core.api.Assertions.assertThat;

import cherry.mastersmith.audit.AuditEntry;
import cherry.mastersmith.audit.AuditService;
import cherry.mastersmith.audit.AuditType;
import cherry.mastersmith.support.ApiTest;
import java.time.Duration;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

/** 監査の画面の API（UI-030）と、外観の設定（UI-020）。 */
class AuditViewTest extends ApiTest {

    @Autowired
    private AuditService audit;

    private String admin;
    private Long taro;

    @BeforeEach
    void setUp() {
        createUser("admin@example.com", true);
        taro = createUser("taro@example.com", false).getId();
        admin = tokenOf("admin@example.com");
    }

    private MvcTestResult search(Object... pairs) {
        Map<String, Object> body = new HashMap<>();
        for (int i = 0; i < pairs.length; i += 2) {
            body.put((String) pairs[i], pairs[i + 1]);
        }
        MvcTestResult result = post("/api/admin/audit/search", admin, body);
        assertThat(result).as(body(result)).hasStatusOk();
        return result;
    }

    @Test
    void 新しい順に並び_どの項目でも絞り込める() {
        clock.advance(Duration.ofMinutes(1));
        String middle = clock.instant().toString();
        audit.success(
                AuditEntry.of(AuditType.GROUP_CREATED, taro).target("営業_1").with("members", 2));
        clock.advance(Duration.ofMinutes(1));
        audit.failure(AuditEntry.of(AuditType.RECORDS_APPLIED, taro).target("sales.orders"), "CHANGES_REJECTED");

        MvcTestResult all = search();
        assertThat(value(all, "$.items[*].type")).isEqualTo(List.of("RECORDS_APPLIED", "GROUP_CREATED", "LOGIN"));
        assertThat(value(all, "$.items[0].actor")).isEqualTo("taro (taro@example.com)");
        assertThat(value(all, "$.items[0].reason")).isEqualTo("CHANGES_REJECTED");
        assertThat(value(search("from", middle), "$.total")).isEqualTo(2);
        assertThat(value(search("to", middle), "$.items[*].type")).isEqualTo(List.of("LOGIN"));
        assertThat(value(search("type", "GROUP_CREATED"), "$.total")).isEqualTo(1);
        assertThat(value(search("result", "FAILURE"), "$.items[*].type")).isEqualTo(List.of("RECORDS_APPLIED"));
        assertThat(value(search("actorUserId", taro), "$.total")).isEqualTo(2);
        assertThat(value(search("target", "ORDERS"), "$.total")).isEqualTo(1);
        // 記号は、そのままの文字として探す
        assertThat(value(search("target", "業_"), "$.total")).isEqualTo(1);
        assertThat(value(search("target", "s_les"), "$.total")).isEqualTo(0);

        MvcTestResult detail = get("/api/admin/audit/" + value(all, "$.items[1].id"), admin);
        assertThat(value(detail, "$.detail.members")).isEqualTo(2);
        assertThat(value(detail, "$.event.target")).isEqualTo("営業_1");
        assertThat(get("/api/admin/audit/0", admin)).hasStatus(404);
    }

    @Test
    void 管理者だけが見られる() {
        String user = tokenOf("taro@example.com");
        assertThat(post("/api/admin/audit/search", user, Map.of())).hasStatus(403);
        assertThat(get("/api/admin/audit/options", user)).hasStatus(403);
        assertThat(put("/api/admin/appearance", user, Map.of("brand", "green", "fontFamily", "sans")))
                .hasStatus(403);
        assertThat(value(get("/api/admin/audit/options", admin), "$.users[*].name"))
                .isEqualTo(List.of("admin (admin@example.com)", "taro (taro@example.com)"));
        assertThat(this.<List<?>>read(get("/api/admin/audit/options", admin), "$.types"))
                .hasSize(AuditType.values().length);
    }

    @Test
    void 外観を変えると_ログインの前の人にも効き_前と後が監査に残る() {
        assertThat(value(get("/api/public-settings", null), "$.appearance"))
                .isEqualTo(Map.of("brand", "blue", "fontFamily", "sans"));

        Map<String, String> after = Map.of("brand", "purple", "fontFamily", "serif");
        assertThat(put("/api/admin/appearance", admin, after)).hasStatusOk();
        assertThat(put("/api/admin/appearance", admin, after)).hasStatusOk();

        assertThat(value(get("/api/public-settings", null), "$.appearance")).isEqualTo(after);
        // 変わらない保存は、監査に残さない
        MvcTestResult changes = search("type", "APPEARANCE_CHANGED");
        assertThat(value(changes, "$.total")).isEqualTo(1);
        MvcTestResult detail = get("/api/admin/audit/" + value(changes, "$.items[0].id"), admin);
        assertThat(value(detail, "$.detail.before.brand")).isEqualTo("blue");
        assertThat(value(detail, "$.detail.after")).isEqualTo(after);
        assertThat(put("/api/admin/appearance", admin, Map.of("brand", "red", "fontFamily", "sans")))
                .hasStatus(400);
        assertThat(put("/api/admin/appearance", admin, Map.of("brand", "blue"))).hasStatus(400);
    }
}
