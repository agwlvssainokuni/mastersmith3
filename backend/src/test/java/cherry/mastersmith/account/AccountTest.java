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

import static java.util.concurrent.TimeUnit.SECONDS;
import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import cherry.mastersmith.support.ApiTest;
import com.icegreen.greenmail.junit5.GreenMailExtension;
import com.icegreen.greenmail.util.ServerSetup;
import jakarta.mail.Message;
import jakarta.mail.Multipart;
import jakarta.mail.Part;
import jakarta.mail.internet.InternetAddress;
import jakarta.mail.internet.MimeMessage;
import jakarta.servlet.http.Cookie;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.ServerSocket;
import java.time.Duration;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

/** 招待・登録・再設定・自分の設定（USR-010〜014・USR-030〜032・USR-040）。メールは本物の SMTP でやり取りする。 */
class AccountTest extends ApiTest {

    /** 止めて起動し直しても同じ番号になるよう、空いている番号を先に決める */
    private static final ServerSetup SMTP = new ServerSetup(freePort(), "127.0.0.1", ServerSetup.PROTOCOL_SMTP);

    @RegisterExtension
    static final GreenMailExtension MAIL = new GreenMailExtension(SMTP).withPerMethodLifecycle(false);

    private static int freePort() {
        try (ServerSocket socket = new ServerSocket(0)) {
            return socket.getLocalPort();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static final String NEW_PASSWORD = "brand new passphrase";
    private static final Pattern LINK = Pattern.compile("(https?://\\S+)#token=([A-Za-z0-9_-]{43})");

    @DynamicPropertySource
    static void mail(DynamicPropertyRegistry registry) {
        registry.add("ms.base-url", () -> "https://ms.example.com");
        registry.add("ms.mail.host", () -> "127.0.0.1");
        registry.add("ms.mail.port", SMTP::getPort);
        registry.add("ms.mail.from", () -> "noreply@example.com");
        registry.add("ms.mail.from-name", () -> "業務の管理");
    }

    private String admin;

    @Autowired
    private InvitationCleanup cleanup;

    @BeforeEach
    void setUp() throws Exception {
        MAIL.purgeEmailFromAllMailboxes();
        createUser("admin@example.com", true);
        admin = tokenOf("admin@example.com");
    }

    private MvcTestResult invite(String email, String language) {
        return post("/api/admin/invitations", admin, Map.of("email", email, "language", language));
    }

    private static String text(Part part) throws Exception {
        if (part.isMimeType("text/plain")) {
            return (String) part.getContent();
        }
        if (part.getContent() instanceof Multipart multipart) {
            StringBuilder result = new StringBuilder();
            for (int i = 0; i < multipart.getCount(); i++) {
                result.append(text(multipart.getBodyPart(i)));
            }
            return result.toString();
        }
        return "";
    }

    private static MimeMessage lastMail() {
        MimeMessage[] messages = MAIL.getReceivedMessages();
        assertThat(messages).isNotEmpty();
        return messages[messages.length - 1];
    }

    private static String tokenInLastMail() throws Exception {
        Matcher link = LINK.matcher(text(lastMail()));
        assertThat(link.find()).isTrue();
        return link.group(2);
    }

    private MvcTestResult register(String token) {
        return register(token, Map.of());
    }

    private MvcTestResult register(String token, Map<String, String> changes) {
        Map<String, String> body = new HashMap<>(Map.of(
                "token", token,
                "displayName", " 佐藤 花子 ",
                "password", NEW_PASSWORD,
                "passwordConfirmation", NEW_PASSWORD,
                "language", "ja"));
        body.putAll(changes);
        return post("/api/registration/complete", null, body);
    }

    private MvcTestResult verify(String token) {
        return post("/api/registration/verify", null, Map.of("token", token));
    }

    private List<String> reasons(String type) {
        return audits().stream()
                .filter(audit -> audit.startsWith(type + ":FAILURE:"))
                .map(audit -> audit.substring(type.length() + 9))
                .toList();
    }

    @Test
    void 招待のリンクから登録して_ログインできる() throws Exception {
        MvcTestResult invited = invite(" Hanako@Example.com ", "ja");
        assertThat(invited).hasStatus(201);
        assertThat(body(invited)).isEqualTo("{\"mailSent\":true}");
        assertThat(lastMail().getSubject()).isEqualTo("MasterSmith への招待");
        assertThat(lastMail().getFrom()[0]).isEqualTo(new InternetAddress("noreply@example.com", "業務の管理"));
        assertThat(((InternetAddress) lastMail().getFrom()[0]).getPersonal()).isEqualTo("業務の管理");
        assertThat(lastMail().getRecipients(Message.RecipientType.TO)[0]).hasToString("hanako@example.com");
        assertThat(text(lastMail()))
                .contains("https://ms.example.com/register#token=", "24 時間", "admin さん")
                .doesNotContain("<", "{{");
        String token = tokenInLastMail();
        assertThat(jdbc.queryForObject("SELECT token_hash FROM invitations", String.class))
                .hasSize(64)
                .isNotEqualTo(token);

        assertThat(body(verify(token))).isEqualTo("{\"email\":\"hanako@example.com\",\"language\":\"ja\"}");
        assertThat(value(get("/api/admin/invitations", admin), "$.items[0].mailStatus"))
                .isEqualTo("SENT");
        assertThat(value(get("/api/admin/invitations", admin), "$.items[0].invitedBy"))
                .isEqualTo("admin");

        assertThat(register(token)).hasStatus(204);

        assertThat(value(get("/api/admin/invitations", admin), "$.total")).isEqualTo(0);
        MvcTestResult login = login("hanako@example.com", NEW_PASSWORD);
        assertThat(value(login, "$.user.displayName")).isEqualTo("佐藤 花子");
        assertThat(value(login, "$.user.admin")).isEqualTo(false);
        assertThat(audits()).contains("INVITATION_ISSUED:SUCCESS", "REGISTRATION_COMPLETED:SUCCESS");

        assertThat(register(token)).hasStatus(404);
        assertThat(verify(token)).hasStatus(404);
        assertThat(users.count()).isEqualTo(2);
        assertThat(reasons("REGISTRATION_COMPLETED")).containsExactly("ALREADY_USED", "ALREADY_USED");
    }

    @Test
    void 終わった招待は_しばらくして消し_招待中のものは残す() throws Exception {
        invite("hanako@example.com", "ja");
        assertThat(register(tokenInLastMail())).hasStatus(204);
        invite("jiro@example.com", "ja");

        clock.advance(Duration.ofDays(90));
        cleanup.run();
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM invitations", Integer.class))
                .isEqualTo(2);

        clock.advance(Duration.ofDays(2));
        cleanup.run();
        assertThat(jdbc.queryForList("SELECT email FROM invitations", String.class))
                .containsExactly("jiro@example.com");
    }

    @Test
    void 使えないリンクは_どれも同じ応答で_理由は監査に残る() throws Exception {
        invite("a@example.com", "ja");
        String first = tokenInLastMail();
        Object id = value(get("/api/admin/invitations", admin), "$.items[0].id");
        assertThat(post("/api/admin/invitations/" + id + "/resend", admin, null))
                .hasStatusOk();
        String second = tokenInLastMail();
        assertThat(second).isNotEqualTo(first);

        clock.advance(Duration.ofHours(24).minusSeconds(1));
        MvcTestResult old = verify(first);
        assertThat(old).hasStatus(404);
        assertThat(verify(second)).hasStatusOk();
        // 期限ちょうどは無効
        clock.advance(Duration.ofSeconds(1));
        MvcTestResult expired = verify(second);
        assertThat(expired).hasStatus(404);
        assertThat(value(expired, "$.detail")).isEqualTo(value(old, "$.detail"));
        admin = tokenOf("admin@example.com");
        assertThat(value(get("/api/admin/invitations", admin), "$.items[0].expired"))
                .isEqualTo(true);

        // 期限切れの招待は、送り直すとまた使える
        post("/api/admin/invitations/" + id + "/resend", admin, null);
        String third = tokenInLastMail();
        assertThat(verify(third)).hasStatusOk();
        assertThat(post("/api/admin/invitations/" + id + "/cancel", admin, null))
                .hasStatus(204);
        assertThat(verify(third)).hasStatus(404);
        assertThat(value(post("/api/admin/invitations/" + id + "/resend", admin, null), "$.reason"))
                .isEqualTo("NOT_PENDING");
        assertThat(reasons("REGISTRATION_COMPLETED")).containsExactly("UNKNOWN_LINK", "EXPIRED", "CANCELLED");
    }

    @Test
    void 招待できないときは_理由が分かる() {
        MvcTestResult invalid = invite("not-an-address", "fr");
        assertThat(invalid).hasStatus(400);
        assertThat(value(invalid, "$.fieldErrors[*].field")).isEqualTo(List.of("email", "language"));

        MvcTestResult registered = invite("ADMIN@example.com", "ja");
        assertThat(registered).hasStatus(409);
        assertThat(value(registered, "$.reason")).isEqualTo("EMAIL_REGISTERED");
        assertThat(value(registered, "$.detail")).isEqualTo("このメールアドレスの利用者は、すでにいます。");

        invite("a@example.com", "ja");
        assertThat(value(invite("a@example.com", "ja"), "$.reason")).isEqualTo("ALREADY_INVITED");
        assertThat(MAIL.getReceivedMessages()).hasSize(1);

        clock.advance(Duration.ofHours(24));
        admin = tokenOf("admin@example.com");
        assertThat(invite("a@example.com", "ja")).hasStatus(201);
        assertThat(value(get("/api/admin/invitations", admin), "$.total")).isEqualTo(1);
        assertThat(jdbc.queryForList("SELECT status FROM invitations ORDER BY id", String.class))
                .containsExactly("REPLACED", "PENDING");
    }

    @Test
    void メールを送れなくても招待は残り_直った後に送り直せる() throws Exception {
        MAIL.stop();
        try {
            MvcTestResult invited = invite("a@example.com", "ja");
            assertThat(invited).hasStatus(201);
            assertThat(body(invited)).isEqualTo("{\"mailSent\":false}");
            assertThat(value(get("/api/admin/invitations", admin), "$.items[0].mailStatus"))
                    .isEqualTo("FAILED");
        } finally {
            MAIL.start();
        }
        Object id = value(get("/api/admin/invitations", admin), "$.items[0].id");
        assertThat(body(post("/api/admin/invitations/" + id + "/resend", admin, null)))
                .isEqualTo("{\"mailSent\":true}");
        assertThat(value(get("/api/admin/invitations", admin), "$.items[0].mailStatus"))
                .isEqualTo("SENT");
        assertThat(verify(tokenInLastMail())).hasStatusOk();
    }

    @Test
    void 招待の言語でメールが届く() throws Exception {
        invite("john@example.com", "en");

        assertThat(lastMail().getSubject()).isEqualTo("Invitation to MasterSmith");
        assertThat(text(lastMail())).contains("within 24 hours").doesNotContainPattern("[\\u3040-\\u30ff]");
        assertThat(value(verify(tokenInLastMail()), "$.language")).isEqualTo("en");
    }

    @Test
    void 入力の誤りがあっても_リンクは使えるまま() throws Exception {
        invite("a@example.com", "ja");
        String token = tokenInLastMail();

        MvcTestResult result = register(
                token, Map.of("displayName", "a\nb", "password", "11 letters.", "passwordConfirmation", "different"));

        assertThat(result).hasStatus(400);
        assertThat(value(result, "$.fieldErrors"))
                .isEqualTo(List.of(
                        Map.of("field", "displayName", "reason", "INVALID_CHARACTER"),
                        Map.of("field", "password", "reason", "TOO_SHORT"),
                        Map.of("field", "passwordConfirmation", "reason", "MISMATCH")));
        assertThat(register(token)).hasStatus(204);
    }

    @Test
    void 同じリンクで同時に登録しても_利用者は1人() throws Exception {
        invite("a@example.com", "ja");
        String token = tokenInLastMail();

        List<Integer> statuses = together(() -> register(token), () -> register(token));

        assertThat(statuses).containsExactlyInAnyOrder(204, 404);
        assertThat(users.count()).isEqualTo(2);
    }

    @Test
    void 同じ宛先へ同時に招待しても_招待は1件() throws Exception {
        List<Integer> statuses = together(() -> invite("a@example.com", "ja"), () -> invite("a@example.com", "ja"));

        assertThat(statuses).containsExactlyInAnyOrder(201, 409);
        assertThat(value(get("/api/admin/invitations", admin), "$.total")).isEqualTo(1);
    }

    private static List<Integer> together(Callable<MvcTestResult> a, Callable<MvcTestResult> b) throws Exception {
        CountDownLatch start = new CountDownLatch(1);
        try (var executor = Executors.newVirtualThreadPerTaskExecutor()) {
            List<Future<Integer>> results = Stream.of(a, b)
                    .map(call -> executor.submit(() -> {
                        start.await();
                        return call.call().getResponse().getStatus();
                    }))
                    .toList();
            start.countDown();
            List<Integer> statuses = new java.util.ArrayList<>();
            for (Future<Integer> result : results) {
                statuses.add(result.get());
            }
            return statuses;
        }
    }

    // ---- 再設定

    private MvcTestResult requestReset(String email) {
        return post("/api/password-reset/request", null, Map.of("email", email));
    }

    private MvcTestResult reset(String token, String password) {
        return post(
                "/api/password-reset/complete",
                null,
                Map.of("token", token, "password", password, "passwordConfirmation", password));
    }

    private Cookie loginCookie(String email, String password) {
        return login(email, password).getResponse().getCookie("ms_refresh");
    }

    private MvcTestResult refresh(Cookie cookie) {
        return mvc.post()
                .uri("/api/auth/session/refresh")
                .header("Origin", "https://ms.example.com")
                .cookie(cookie)
                .exchange();
    }

    @Test
    void 再設定すると_ロックが解け_すべての端末のログインが切れる() throws Exception {
        createUser("taro@example.com", false);
        Cookie before = loginCookie("taro@example.com", PASSWORD);
        String accessBefore = tokenOf("taro@example.com");
        for (int i = 0; i < 5; i++) {
            login("taro@example.com", "wrong");
        }
        assertThat(login("taro@example.com", PASSWORD)).hasStatus(401);

        assertThat(requestReset("Taro@example.com")).hasStatus(204);
        await().atMost(30, SECONDS).until(() -> MAIL.getReceivedMessages().length == 1);
        assertThat(lastMail().getSubject()).isEqualTo("MasterSmith のパスワードの再設定");
        assertThat(text(lastMail())).contains("https://ms.example.com/password-reset#token=", "1 時間");
        String token = tokenInLastMail();
        assertThat(post("/api/password-reset/verify", null, Map.of("token", token)))
                .hasStatus(204);
        assertThat(reset(token, "short")).hasStatus(400);

        assertThat(reset(token, NEW_PASSWORD)).hasStatus(204);

        assertThat(login("taro@example.com", NEW_PASSWORD)).hasStatusOk();
        assertThat(login("taro@example.com", PASSWORD)).hasStatus(401);
        assertThat(refresh(before)).hasStatus(401);
        // 前の端末は、期限を待たずに、次の操作から使えない
        assertThat(get("/api/me/preferences", accessBefore)).hasStatus(401);
        assertThat(reset(token, "another passphrase")).hasStatus(404);
        assertThat(audits()).contains("PASSWORD_RESET:SUCCESS", "PASSWORD_RESET:FAILURE:ALREADY_USED");
    }

    @Test
    void 登録していない人と止められた人には_同じ応答で_メールは送らない() {
        createUser("stopped@example.com", false);
        jdbc.update("UPDATE users SET suspended = TRUE WHERE email = 'stopped@example.com'");
        createUser("taro@example.com", false);

        MvcTestResult unknown = requestReset("nobody@example.com");
        MvcTestResult stopped = requestReset("stopped@example.com");
        MvcTestResult known = requestReset("taro@example.com");

        assertThat(List.of(unknown, stopped, known)).allSatisfy(result -> {
            assertThat(result).hasStatus(204);
            assertThat(body(result)).isEmpty();
        });
        // 後から頼んだ1通だけが届く
        await().atMost(30, SECONDS).until(() -> MAIL.getReceivedMessages().length > 0);
        await().during(1, SECONDS).atMost(30, SECONDS).until(() -> MAIL.getReceivedMessages().length == 1);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM password_resets", Integer.class))
                .isEqualTo(1);
    }

    @Test
    void 新しく頼むと_前のリンクは使えない() throws Exception {
        createUser("taro@example.com", false);
        requestReset("taro@example.com");
        await().atMost(30, SECONDS).until(() -> MAIL.getReceivedMessages().length == 1);
        String first = tokenInLastMail();
        requestReset("taro@example.com");
        await().atMost(30, SECONDS).until(() -> MAIL.getReceivedMessages().length == 2);
        String second = tokenInLastMail();

        assertThat(reset(first, NEW_PASSWORD)).hasStatus(404);
        clock.advance(Duration.ofHours(1));
        assertThat(reset(second, NEW_PASSWORD)).hasStatus(404);
        assertThat(reasons("PASSWORD_RESET")).containsExactly("UNKNOWN_LINK", "EXPIRED");
        assertThat(login("taro@example.com", PASSWORD)).hasStatusOk();
    }

    // ---- 自分の設定

    private static Map<String, String> preferences(Map<String, String> changes) {
        Map<String, String> result = new HashMap<>(Map.of(
                "displayName", "太郎",
                "language", "en",
                "theme", "dark",
                "fontSize", "lg",
                "timeZone", "Europe/Paris"));
        result.putAll(changes);
        return result;
    }

    @Test
    void 設定は_別の端末でログインしても同じ() {
        createUser("taro@example.com", false);
        String token = tokenOf("taro@example.com");

        assertThat(put("/api/me/preferences", token, preferences(Map.of()))).hasStatusOk();

        MvcTestResult login = login("taro@example.com", PASSWORD);
        assertThat(this.<Map<String, Object>>read(login, "$.user"))
                .containsAllEntriesOf(preferences(Map.of()))
                .containsEntry("admin", false);
        assertThat(value(put("/api/me/preferences", token, preferences(Map.of("timeZone", ""))), "$.timeZone"))
                .isNull();
        MvcTestResult invalid = put(
                "/api/me/preferences",
                token,
                preferences(Map.of("displayName", " ", "theme", "neon", "timeZone", "Mars/Base")));
        assertThat(value(invalid, "$.fieldErrors[*].field")).isEqualTo(List.of("displayName", "theme", "timeZone"));
    }

    @Test
    void パスワードを変えると_ほかの端末だけログインが切れる() {
        createUser("taro@example.com", false);
        Cookie other = loginCookie("taro@example.com", PASSWORD);
        String token = tokenOf("taro@example.com");

        MvcTestResult wrong = post(
                "/api/me/password",
                token,
                Map.of("currentPassword", "wrong", "newPassword", "password1234", "newPasswordConfirmation", "x"));
        assertThat(value(wrong, "$.fieldErrors[*].reason")).isEqualTo(List.of("MISMATCH", "TOO_COMMON", "MISMATCH"));

        MvcTestResult changed = post(
                "/api/me/password",
                token,
                Map.of(
                        "currentPassword", PASSWORD,
                        "newPassword", NEW_PASSWORD,
                        "newPasswordConfirmation", NEW_PASSWORD));

        assertThat(changed).hasStatusOk();
        assertThat(get("/api/me/preferences", read(changed, "$.accessToken"))).hasStatusOk();
        assertThat(refresh(changed.getResponse().getCookie("ms_refresh"))).hasStatusOk();
        assertThat(refresh(other)).hasStatus(401);
        assertThat(get("/api/me/preferences", token)).hasStatus(401);
        assertThat(login("taro@example.com", NEW_PASSWORD)).hasStatusOk();
        assertThat(audits()).contains("PASSWORD_CHANGED:FAILURE:VALIDATION_FAILED", "PASSWORD_CHANGED:SUCCESS");
    }
}
