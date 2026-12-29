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
package cherry.mastersmith.auth;

import static org.assertj.core.api.Assertions.assertThat;

import cherry.mastersmith.support.ApiTest;
import cherry.mastersmith.user.User;
import jakarta.servlet.http.Cookie;
import java.time.Duration;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.test.web.servlet.assertj.MvcTestResult;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/** ログイン・ロック・トークン（AUT-001〜015）。 */
class AuthTest extends ApiTest {

    @Autowired
    private TokenService tokens;

    @Autowired
    private PlatformTransactionManager transactionManager;

    private static final String EMAIL = "taro@example.com";

    @Autowired
    LoginAttemptRepository attempts;

    @Autowired
    RefreshTokenRepository refreshTokens;

    private MvcTestResult refresh(String token) {
        return mvc.post()
                .uri("/api/auth/session/refresh")
                .header(HttpHeaders.ORIGIN, "http://localhost")
                .cookie(new Cookie(SessionResponses.COOKIE, token))
                .exchange();
    }

    private static String cookieOf(MvcTestResult result) {
        return result.getResponse().getCookie(SessionResponses.COOKIE).getValue();
    }

    @Autowired
    private RefreshTokenCleanup cleanup;

    @Test
    void ログインすると_トークンと_利用者と_Cookie_が返る() {
        createUser(EMAIL, false);

        MvcTestResult result = login(" Taro@Example.com ", PASSWORD);

        assertThat(result).hasStatusOk();
        assertThat(read(result, "$.user.displayName").toString()).isEqualTo("taro");
        assertThat(read(result, "$.expiresAt").toString()).isEqualTo("2026-12-27T00:10:00Z");
        assertThat(result.getResponse().getHeader(HttpHeaders.SET_COOKIE))
                .contains("HttpOnly", "Secure", "SameSite=Strict", "Path=/api/auth/session");
        assertThat(audits()).containsExactly("LOGIN:SUCCESS");
        assertThat(get("/api/me/preferences", read(result, "$.accessToken"))).hasStatusOk();
    }

    @Test
    void 失敗の応答からは_理由が分からない() {
        createUser(EMAIL, false);
        User suspended = createUser("stop@example.com", false);
        suspended.setSuspended(true);
        users.save(suspended);

        List<MvcTestResult> results = List.of(
                login(EMAIL, "wrong password!!"),
                login("nobody@example.com", PASSWORD),
                login("stop@example.com", PASSWORD),
                login(EMAIL, "あ".repeat(25)));

        assertThat(results).allSatisfy(result -> {
            assertThat(result).hasStatus(401);
            assertThat(read(result, "$.code").toString()).isEqualTo("AUTHENTICATION_FAILED");
            assertThat(read(result, "$.detail").toString()).isEqualTo(read(results.getFirst(), "$.detail"));
        });
        assertThat(audits())
                .containsExactly(
                        "LOGIN:FAILURE:PASSWORD_MISMATCH",
                        "LOGIN:FAILURE:UNKNOWN_USER",
                        "LOGIN:FAILURE:SUSPENDED",
                        "LOGIN:FAILURE:PASSWORD_MISMATCH");
        assertThat(auditEvents().get(1).getDetail()).contains("n***@example.com");
    }

    @Test
    void いない人として何度間違えても_だれもロックされない() {
        createUser(EMAIL, false);
        for (int i = 0; i < 10; i++) {
            assertThat(login("nobody@example.com", PASSWORD)).hasStatus(401);
        }
        assertThat(audits()).hasSize(10).containsOnly("LOGIN:FAILURE:UNKNOWN_USER");
        assertThat(login(EMAIL, PASSWORD)).hasStatusOk();
    }

    @Test
    void 五回続けて間違えるとロックし_15分で解ける() {
        Long userId = createUser(EMAIL, false).getId();

        for (int i = 0; i < 4; i++) {
            assertThat(login(EMAIL, "wrong password!!")).hasStatus(401);
        }
        assertThat(attempts.findById(userId).orElseThrow().getFailureCount()).isEqualTo(4);
        assertThat(attempts.findById(userId).orElseThrow().getLockedUntil()).isNull();

        assertThat(login(EMAIL, "wrong password!!")).hasStatus(401);
        assertThat(attempts.findById(userId).orElseThrow().getLockedUntil())
                .isEqualTo(clock.instant().plus(Duration.ofMinutes(15)));
        assertThat(audits()).contains("ACCOUNT_LOCKED:SUCCESS");

        clock.advance(Duration.ofMinutes(15).minusSeconds(1));
        assertThat(login(EMAIL, PASSWORD)).hasStatus(401);
        assertThat(audits()).last().isEqualTo("LOGIN:FAILURE:ACCOUNT_LOCKED");

        clock.advance(Duration.ofSeconds(1));
        assertThat(login(EMAIL, PASSWORD)).hasStatusOk();
        assertThat(attempts.findById(userId).orElseThrow().getFailureCount()).isZero();
    }

    @Test
    void 成功すると_失敗の回数は_0_に戻る() {
        Long userId = createUser(EMAIL, false).getId();
        for (int i = 0; i < 4; i++) {
            login(EMAIL, "wrong password!!");
        }
        login(EMAIL, PASSWORD);
        for (int i = 0; i < 4; i++) {
            login(EMAIL, "wrong password!!");
        }

        assertThat(attempts.findById(userId).orElseThrow().getLockedUntil()).isNull();
    }

    @Test
    void アクセストークンは_10分で切れる() {
        createUser(EMAIL, false);
        String token = tokenOf(EMAIL);

        clock.advance(Duration.ofMinutes(10).minusSeconds(1));
        assertThat(get("/api/me/preferences", token)).hasStatusOk();
        clock.advance(Duration.ofSeconds(1));
        assertThat(get("/api/me/preferences", token)).hasStatus(401);
        assertThat(get("/api/me/preferences", token + "x")).hasStatus(401);
        assertThat(get("/api/me/preferences", null)).hasStatus(401);
    }

    @Test
    void 止めた利用者と_外した管理者は_次の要求から断る() {
        User user = createUser("admin@example.com", true);
        String token = tokenOf("admin@example.com");
        assertThat(get("/api/admin/no-such", token)).hasStatus(404);

        user.setAdmin(false);
        users.save(user);
        assertThat(get("/api/admin/no-such", token)).hasStatus(403);
        assertThat(audits()).last().isEqualTo("ACCESS_DENIED:FAILURE:NOT_ADMIN");

        user.setSuspended(true);
        users.save(user);
        assertThat(get("/api/me/preferences", token)).hasStatus(401);
    }

    @Test
    void 更新すると新しいトークンに替わり_重なった更新は待たされるだけになる() {
        createUser(EMAIL, false);
        String first = cookieOf(login(EMAIL, PASSWORD));

        MvcTestResult refreshed = refresh(first);
        assertThat(refreshed).hasStatusOk();
        String second = cookieOf(refreshed);
        assertThat(second).isNotEqualTo(first);

        clock.advance(Duration.ofSeconds(10));
        MvcTestResult conflict = refresh(first);
        assertThat(conflict).hasStatus(409);
        assertThat(read(conflict, "$.code").toString()).isEqualTo("REFRESH_CONFLICT");
        assertThat(refresh(second)).hasStatusOk();
    }

    @Test
    void 使用済みのトークンが後から届くと_同じ系列をすべて失効させる() {
        Long userId = createUser(EMAIL, false).getId();
        String first = cookieOf(login(EMAIL, PASSWORD));
        String second = cookieOf(refresh(first));
        String otherDevice = cookieOf(login(EMAIL, PASSWORD));

        clock.advance(Duration.ofSeconds(11));
        assertThat(refresh(first)).hasStatus(401);

        assertThat(refresh(second)).hasStatus(401);
        assertThat(refresh(otherDevice)).hasStatusOk();
        assertThat(refreshTokens.findByUserId(userId))
                .filteredOn(token -> token.getRevokedAt() != null)
                .hasSize(2);
        assertThat(audits()).contains("TOKEN_REUSED:SUCCESS");
    }

    @Test
    void 同時の更新は_片方だけが成功する() throws Exception {
        createUser(EMAIL, false);
        String token = cookieOf(login(EMAIL, PASSWORD));

        List<Integer> statuses = new ArrayList<>();
        try (ExecutorService executor = Executors.newFixedThreadPool(2)) {
            Callable<Integer> task = () -> refresh(token).getResponse().getStatus();
            for (Future<Integer> future : executor.invokeAll(List.of(task, task))) {
                statuses.add(future.get());
            }
        }

        assertThat(statuses).containsExactlyInAnyOrder(200, 409);
    }

    @Test
    void 初めてのログインが重なっても_どちらの失敗も数える() throws Exception {
        Long id = createUser(EMAIL, false).getId();

        try (ExecutorService executor = Executors.newFixedThreadPool(4)) {
            Callable<Integer> task = () -> login(EMAIL, "wrong").getResponse().getStatus();
            for (Future<Integer> future : executor.invokeAll(List.of(task, task, task, task))) {
                assertThat(future.get()).isEqualTo(401);
            }
        }

        assertThat(jdbc.queryForObject("SELECT failure_count FROM login_attempts WHERE user_id = ?", Integer.class, id))
                .isEqualTo(4);
        assertThat(audits()).hasSize(4).containsOnly("LOGIN:FAILURE:PASSWORD_MISMATCH");
    }

    @Test
    void すべての端末を切っている間に届いた更新は_終わりを待ってから断る() throws Exception {
        Long id = createUser(EMAIL, false).getId();
        String token = cookieOf(login(EMAIL, PASSWORD));

        try (ExecutorService executor = Executors.newSingleThreadExecutor()) {
            Future<Integer> late = new TransactionTemplate(transactionManager).execute(status -> {
                tokens.revokeAll(id);
                return executor.submit(() -> refresh(token).getResponse().getStatus());
            });
            assertThat(late.get()).isEqualTo(401);
        }

        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM refresh_tokens WHERE revoked_at IS NULL", Integer.class))
                .isZero();
    }

    @Test
    void 使えない文字の入ったメールアドレスも_同じ応答で断る() {
        assertThat(login("ta\0ro@example.com", PASSWORD)).hasStatus(401);
        assertThat(login("x".repeat(300) + "@example.com", PASSWORD)).hasStatus(401);
        assertThat(audits()).containsExactly("LOGIN:FAILURE:UNKNOWN_USER", "LOGIN:FAILURE:UNKNOWN_USER");
    }

    @Test
    void 期限が切れたトークンでは更新できない() {
        createUser(EMAIL, false);
        String token = cookieOf(login(EMAIL, PASSWORD));

        clock.advance(Duration.ofHours(24));
        assertThat(refresh(token)).hasStatus(401);

        // 切れたトークンは、しばらくして消す
        cleanup.run();
        assertThat(tokenCount()).isEqualTo(1);
        clock.advance(Duration.ofDays(8));
        login(EMAIL, PASSWORD);
        cleanup.run();
        assertThat(tokenCount()).isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT MIN(issued_at) FROM refresh_tokens", OffsetDateTime.class)
                        .toInstant())
                .isEqualTo(clock.instant());
    }

    private Integer tokenCount() {
        return jdbc.queryForObject("SELECT COUNT(*) FROM refresh_tokens", Integer.class);
    }

    @Test
    void 別のサイトからの更新は断る() {
        createUser(EMAIL, false);
        String token = cookieOf(login(EMAIL, PASSWORD));

        for (String origin : new String[] {null, "https://evil.example.com"}) {
            var request =
                    mvc.post().uri("/api/auth/session/refresh").cookie(new Cookie(SessionResponses.COOKIE, token));
            MvcTestResult result = (origin == null ? request : request.header(HttpHeaders.ORIGIN, origin)).exchange();
            assertThat(result).hasStatus(403);
        }
        assertThat(refresh(token)).hasStatusOk();
    }

    @Test
    void ログアウトすると_そのトークンは使えない() {
        createUser(EMAIL, false);
        String token = cookieOf(login(EMAIL, PASSWORD));

        MvcTestResult result = mvc.post()
                .uri("/api/auth/session/logout")
                .header(HttpHeaders.ORIGIN, "http://localhost")
                .cookie(new Cookie(SessionResponses.COOKIE, token))
                .exchange();

        assertThat(result).hasStatus(204);
        assertThat(result.getResponse().getHeader(HttpHeaders.SET_COOKIE)).contains("Max-Age=0");
        assertThat(refresh(token)).hasStatus(401);
        assertThat(audits()).last().isEqualTo("LOGOUT:SUCCESS");
    }
}
