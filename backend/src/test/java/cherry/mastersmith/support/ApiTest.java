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
package cherry.mastersmith.support;

import static org.assertj.core.api.Assertions.assertThat;

import cherry.mastersmith.audit.AuditEvent;
import cherry.mastersmith.audit.AuditEventRepository;
import cherry.mastersmith.user.PasswordPolicy;
import cherry.mastersmith.user.User;
import cherry.mastersmith.user.UserRepository;
import com.jayway.jsonpath.JsonPath;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;
import tools.jackson.databind.ObjectMapper;

/**
 * アプリ全体を起動し、API から内部DB までを通すテストの土台。
 *
 * <p>内部DB は H2。同じテストを PostgreSQL で流すときは、サブクラスに {@link PostgresInternalDb} を import する。
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import(ApiTest.Config.class)
@TestPropertySource(
        properties = {
            "spring.datasource.url=jdbc:h2:mem:internal;DB_CLOSE_DELAY=-1",
            "ms.auth.jwt-secret=" + ApiTest.TEST_KEY,
            "ms.auth.requests-per-minute=1000000",
            "ms.csv.max-export-rows=1000",
            "ms.records.max-changes=100",
            "MS_LOG_FORMAT=text",
        })
public abstract class ApiTest {

    /** 文字 0 を 32 個並べて Base64 にした、テスト専用の鍵 */
    static final String TEST_KEY = "MDAwMDAwMDAwMDAwMDAwMDAwMDAwMDAwMDAwMDAwMDA=";

    public static final String PASSWORD = "correct horse battery";

    @TestConfiguration
    static class Config {
        @Bean
        @Primary
        MutableClock mutableClock() {
            return new MutableClock();
        }
    }

    /** 消す順（参照する側が先） */
    private static final List<String> TABLES = List.of(
            "audit_events",
            "dsl_parts",
            "dsl_revisions",
            "work_roles",
            "role_permissions",
            "role_assignments",
            "roles",
            "user_group_members",
            "user_groups",
            "password_resets",
            "invitations",
            "refresh_tokens",
            "login_attempts",
            "users");

    @Autowired
    protected MockMvcTester mvc;

    @Autowired
    protected ObjectMapper objectMapper;

    @Autowired
    protected MutableClock clock;

    @Autowired
    protected JdbcTemplate jdbc;

    @Autowired
    protected UserRepository users;

    @Autowired
    private AuditEventRepository auditEvents;

    @Autowired
    private PasswordPolicy passwords;

    @BeforeEach
    void cleanUp() {
        clock.reset();
        TABLES.forEach(table -> jdbc.update("DELETE FROM " + table));
        jdbc.update("UPDATE appearance SET brand = 'BLUE', font_family = 'SANS'");
    }

    protected User createUser(String email, boolean admin) {
        User user = new User(email, email.split("@")[0], passwords.hash(PASSWORD), "ja", clock.instant());
        user.setAdmin(admin);
        return users.save(user);
    }

    protected MvcTestResult login(String email, String password) {
        return call(HttpMethod.POST, "/api/auth/login", null, Map.of("email", email, "password", password));
    }

    /** ログインして、アクセストークンを返す。 */
    protected String tokenOf(String email) {
        return read(login(email, PASSWORD), "$.accessToken");
    }

    protected MvcTestResult call(HttpMethod method, String path, String token, Object body) {
        MockMvcTester.MockMvcRequestBuilder request = mvc.method(method).uri(path);
        if (token != null) {
            request = request.header(HttpHeaders.AUTHORIZATION, "Bearer " + token);
        }
        if (body != null) {
            request = request.contentType(MediaType.APPLICATION_JSON).content(objectMapper.writeValueAsString(body));
        }
        return request.exchange();
    }

    protected MvcTestResult get(String path, String token) {
        return call(HttpMethod.GET, path, token, null);
    }

    protected MvcTestResult post(String path, String token, Object body) {
        return call(HttpMethod.POST, path, token, body);
    }

    protected MvcTestResult put(String path, String token, Object body) {
        return call(HttpMethod.PUT, path, token, body);
    }

    protected MvcTestResult delete(String path, String token) {
        return call(HttpMethod.DELETE, path, token, null);
    }

    /** ファイルを1つ送る。 */
    protected MvcTestResult upload(String path, String token, String content) {
        return mvc.post()
                .uri(path)
                .multipart()
                .file(new MockMultipartFile("file", content.getBytes(StandardCharsets.UTF_8)))
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                .exchange();
    }

    /** ファイルを1つと、ほかの項目を、同じ本文で送る。 */
    protected MvcTestResult upload(String path, String token, byte[] content, Map<String, String> fields) {
        var request = mvc.post().uri(path).multipart().file(new MockMultipartFile("file", content));
        for (var field : fields.entrySet()) {
            request = request.param(field.getKey(), field.getValue());
        }
        return request.header(HttpHeaders.AUTHORIZATION, "Bearer " + token).exchange();
    }

    /** DSL をプレビューに置いて、適用する。 */
    protected void applyDsl(String adminToken, String content) {
        assertThat(mvc.post()
                        .uri("/api/admin/dsl/preview?source=PASTE")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken)
                        .contentType("application/yaml")
                        .content(content)
                        .exchange())
                .hasStatus(204);
        String previewId = read(get("/api/admin/dsl", adminToken), "$.preview.previewId");
        assertThat(post("/api/admin/dsl/apply", adminToken, Map.of("previewId", previewId)))
                .hasStatus(204);
    }

    /** テストの資源を文字として読む。 */
    protected static String resource(String path) {
        try (InputStream in = ApiTest.class.getResourceAsStream(path)) {
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    protected <T> T read(MvcTestResult result, String path) {
        return JsonPath.read(body(result), path);
    }

    /** 応答の中の1つの値。型を決めずに比べるときに使う。 */
    protected Object value(MvcTestResult result, String path) {
        return read(result, path);
    }

    protected String body(MvcTestResult result) {
        return new String(result.getResponse().getContentAsByteArray(), StandardCharsets.UTF_8);
    }

    /** 監査の記録。並べ替えずに読むと、PostgreSQL では残した順にならないことがある */
    protected List<AuditEvent> auditEvents() {
        return auditEvents.findAll(Sort.by("id"));
    }

    protected List<String> audits() {
        return auditEvents().stream().map(ApiTest::describe).toList();
    }

    private static String describe(AuditEvent event) {
        return event.getType() + ":" + event.getResult() + (event.getReason() == null ? "" : ":" + event.getReason());
    }
}
