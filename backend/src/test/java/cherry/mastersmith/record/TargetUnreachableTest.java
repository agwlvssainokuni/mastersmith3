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

import static org.assertj.core.api.Assertions.assertThat;

import cherry.mastersmith.support.ApiTest;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

/** 対象DB に届かないとき（COM-004・REC-050）。アプリは起動し、業務データの操作だけができない。 */
@TestPropertySource(
        properties = {
            "ms.target.type=postgresql",
            "ms.target.host=localhost",
            // だれも待ち受けていない番号
            "ms.target.port=1",
            "ms.target.database=app",
            "ms.target.schema=sales",
            "ms.target.username=reader",
            "ms.target.password=secret-of-reader",
        })
class TargetUnreachableTest extends ApiTest {

    private void assertUnavailable(MvcTestResult result) {
        assertThat(result).as(body(result)).hasStatus(503);
        assertThat(value(result, "$.code")).isEqualTo("TARGET_DB_UNAVAILABLE");
        assertThat(result).headers().hasValue("Retry-After", "5");
        assertThat(body(result)).doesNotContain("localhost", "secret-of-reader", "reader");
    }

    @Test
    void 起動はでき_業務データの操作だけを断る() {
        Long id = createUser("admin@example.com", true).getId();
        String admin = tokenOf("admin@example.com");
        assertThat(get("/actuator/health", null)).hasStatusOk();

        assertUnavailable(post("/api/admin/dsl/preview/generate", admin, null));

        // DSL は用意できる。照らし合わせができないことは、警告になる
        applyDsl(admin, resource("/dsl/valid-sample.yaml"));
        applyRole(admin, id);
        assertThat(get("/api/me/navigation", admin)).hasStatusOk();
        assertUnavailable(post("/api/records/search", admin, Map.of("schema", "sales", "table", "dept_mst")));
    }

    private void applyRole(String admin, Long id) {
        assertThat(post("/api/admin/roles", admin, Map.of("name", "販売"))).hasStatus(201);
        Object role = value(get("/api/admin/roles", admin), "$[0].id");
        assertThat(post(
                        "/api/admin/roles/" + role + "/assignments",
                        admin,
                        Map.of("userIds", List.of(id), "groupIds", List.of())))
                .hasStatus(204);
        assertThat(put(
                        "/api/admin/roles/" + role + "/permissions",
                        admin,
                        Map.of("scopes", List.of(Map.of("schema", "sales")), "field", "MAIN", "value", "READ")))
                .hasStatus(204);
    }
}
