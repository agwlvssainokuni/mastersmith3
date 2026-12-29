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
package cherry.mastersmith.account;

import static org.assertj.core.api.Assertions.assertThat;

import cherry.mastersmith.support.ApiTest;
import cherry.mastersmith.user.User;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.RepeatedTest;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

/** 利用者の管理（USR-020〜022）。 */
class UserAdminTest extends ApiTest {

    private User admin;
    private User taro;
    private String token;

    @BeforeEach
    void setUp() {
        admin = createUser("admin@example.com", true);
        taro = createUser("taro@example.com", false);
        token = tokenOf("admin@example.com");
    }

    private MvcTestResult operate(User user, String operation) {
        return post("/api/admin/users/" + user.getId() + "/" + operation, token, null);
    }

    private Object reason(MvcTestResult result) {
        assertThat(result).hasStatus(409);
        return value(result, "$.reason");
    }

    @Test
    void 氏名かメールアドレスの一部で探せる() {
        assertThat(value(get("/api/admin/users", token), "$.items[*].email"))
                .isEqualTo(List.of("admin@example.com", "taro@example.com"));
        assertThat(value(get("/api/admin/users?text=TARO", token), "$.items[*].displayName"))
                .isEqualTo(List.of("taro"));
        assertThat(value(get("/api/admin/users?text=%25", token), "$.total")).isEqualTo(0);
        assertThat(value(get("/api/admin/users?page=2", token), "$.items")).isEqualTo(List.of());
        assertThat(body(get("/api/admin/users", token))).doesNotContain("password", "$2a$");
        assertThat(get("/api/admin/users", tokenOf("taro@example.com"))).hasStatus(403);
    }

    @Test
    void 止めると_すぐに使えなくなる() {
        String user = tokenOf("taro@example.com");
        assertThat(operate(taro, "suspend")).hasStatus(204);

        assertThat(get("/api/me/preferences", user)).hasStatus(401);
        assertThat(login("taro@example.com", PASSWORD)).hasStatus(401);
        assertThat(jdbc.queryForObject(
                        "SELECT COUNT(*) FROM refresh_tokens WHERE revoked_at IS NULL AND user_id = " + taro.getId(),
                        Integer.class))
                .isZero();
        assertThat(reason(operate(taro, "suspend"))).isEqualTo("NO_CHANGE");

        assertThat(operate(taro, "resume")).hasStatus(204);
        assertThat(login("taro@example.com", PASSWORD)).hasStatusOk();
        assertThat(audits()).contains("USER_SUSPENDED:SUCCESS", "USER_RESUMED:SUCCESS");
    }

    @Test
    void 管理者にする_外す() {
        assertThat(operate(taro, "grant-admin")).hasStatus(204);
        String other = tokenOf("taro@example.com");
        assertThat(get("/api/admin/users", other)).hasStatusOk();
        assertThat(reason(operate(taro, "grant-admin"))).isEqualTo("NO_CHANGE");

        assertThat(operate(taro, "revoke-admin")).hasStatus(204);
        // 前に発行したトークンでも、すぐに効く
        assertThat(get("/api/admin/users", other)).hasStatus(403);
    }

    @Test
    void 自分自身の管理者を外すことも_自分を止めることもできない() {
        assertThat(reason(operate(admin, "revoke-admin"))).isEqualTo("SELF_OPERATION");
        assertThat(reason(operate(admin, "suspend"))).isEqualTo("SELF_OPERATION");
        assertThat(post("/api/admin/users/999999/suspend", token, null)).hasStatus(404);
        assertThat(audits()).contains("ADMIN_REVOKED:FAILURE:SELF_OPERATION", "USER_SUSPENDED:FAILURE:SELF_OPERATION");
    }

    @RepeatedTest(5)
    void 二人の管理者が同時に互いを外しても_一人は残る() throws Exception {
        users.findById(taro.getId()).ifPresent(user -> {
            user.setAdmin(true);
            users.save(user);
        });
        String other = tokenOf("taro@example.com");
        CountDownLatch start = new CountDownLatch(1);

        try (var executor = Executors.newVirtualThreadPerTaskExecutor()) {
            var first = executor.submit(() -> {
                start.await();
                return post("/api/admin/users/" + taro.getId() + "/revoke-admin", token, null)
                        .getResponse()
                        .getStatus();
            });
            var second = executor.submit(() -> {
                start.await();
                return post("/api/admin/users/" + admin.getId() + "/suspend", other, null)
                        .getResponse()
                        .getStatus();
            });
            start.countDown();

            List<Integer> statuses = List.of(first.get(), second.get());
            assertThat(statuses).containsOnlyOnce(204);
            assertThat(statuses).allMatch(status -> List.of(204, 401, 403, 409).contains(status));
        }
        assertThat(users.existsByAdminTrueAndSuspendedFalse()).isTrue();
    }

    @Test
    void ロックが見え_戻すとログインできる() {
        for (int i = 0; i < 5; i++) {
            login("taro@example.com", "wrong");
        }
        assertThat(value(get("/api/admin/users?text=taro", token), "$.items[0].failureCount"))
                .isEqualTo(5);
        assertThat(value(get("/api/admin/users?text=taro", token), "$.items[0].lockedUntil"))
                .isNotNull();

        assertThat(operate(taro, "reset-login-failures")).hasStatus(204);

        assertThat(login("taro@example.com", PASSWORD)).hasStatusOk();
        assertThat(reason(operate(taro, "reset-login-failures"))).isEqualTo("NO_CHANGE");
        assertThat(audits()).contains("LOGIN_FAILURES_RESET:SUCCESS");
    }

    @Test
    void 期限の過ぎたロックは_失敗なしとして見せる() {
        for (int i = 0; i < 5; i++) {
            login("taro@example.com", "wrong");
        }
        clock.advance(Duration.ofMinutes(15));
        token = tokenOf("admin@example.com");

        assertThat(value(get("/api/admin/users?text=taro", token), "$.items[0].failureCount"))
                .isEqualTo(0);
        assertThat(value(get("/api/admin/users?text=taro", token), "$.items[0].lockedUntil"))
                .isNull();
    }

    @Test
    void 氏名と言語を変えられる() {
        String path = "/api/admin/users/" + taro.getId();
        assertThat(put(path, token, Map.of("displayName", "山田 太郎", "language", "en")))
                .hasStatus(204);
        assertThat(value(login("taro@example.com", PASSWORD), "$.user.displayName"))
                .isEqualTo("山田 太郎");
        assertThat(auditEvents().stream()
                        .filter(event -> event.getType().name().equals("USER_UPDATED"))
                        .map(event -> event.getDetail()))
                .containsExactly("{\"changed\":[\"displayName\",\"language\"]}");
        assertThat(put(path, token, Map.of("displayName", "", "language", "xx")))
                .hasStatus(400);
    }

    @Test
    void メールの設定が無ければ_招待も再設定もできない() {
        MvcTestResult invited =
                post("/api/admin/invitations", token, Map.of("email", "a@example.com", "language", "ja"));
        assertThat(invited).hasStatus(503);
        assertThat(value(invited, "$.code")).isEqualTo("MAIL_NOT_CONFIGURED");
        assertThat(post("/api/password-reset/request", null, Map.of("email", "taro@example.com")))
                .hasStatus(503);
    }
}
