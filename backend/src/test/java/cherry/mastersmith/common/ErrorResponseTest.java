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
package cherry.mastersmith.common;

import static org.assertj.core.api.Assertions.assertThat;

import cherry.mastersmith.support.ApiTest;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

/** エラー応答の形（COM-002）と、応答のヘッダー（COM-020）。 */
class ErrorResponseTest extends ApiTest {

    @Test
    void 日本語と英語で返す() {
        assertThat(read(get("/api/me/preferences", null), "$.title").toString()).isEqualTo("ログインが必要です");

        MvcTestResult english = mvc.get()
                .uri("/api/me/preferences")
                .header(HttpHeaders.ACCEPT_LANGUAGE, "fr, en;q=0.8")
                .exchange();
        assertThat(english).hasStatus(401).hasContentType(MediaType.APPLICATION_PROBLEM_JSON);
        assertThat(read(english, "$.title").toString()).isEqualTo("Login required");
        assertThat(read(english, "$.code").toString()).isEqualTo("AUTHENTICATION_REQUIRED");
        assertThat(read(english, "$.traceId").toString()).matches("[0-9a-f]{32}");
    }

    @Test
    void 項目の誤りは_すべて並べる() {
        MvcTestResult result = login(" ", "");

        assertThat(result).hasStatus(400);
        assertThat(body(result))
                .contains("\"fieldErrors\":[{\"field\":\"email\",\"reason\":\"REQUIRED\"},"
                        + "{\"field\":\"password\",\"reason\":\"REQUIRED\"}]");
    }

    @Test
    void 読めない本文や_違う方法は_決まった形で断る() {
        MvcTestResult malformed = mvc.post()
                .uri("/api/auth/login")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{")
                .exchange();
        assertThat(read(malformed, "$.code").toString()).isEqualTo("MALFORMED_REQUEST");

        MvcTestResult text = mvc.post()
                .uri("/api/auth/login")
                .contentType(MediaType.TEXT_PLAIN)
                .content("x")
                .exchange();
        assertThat(read(text, "$.code").toString()).isEqualTo("UNSUPPORTED_MEDIA_TYPE");

        createUser("taro@example.com", false);
        String token = tokenOf("taro@example.com");
        assertThat(get("/api/no-such", token)).hasStatus(404);
        assertThat(post("/api/me/preferences", token, "{}")).hasStatus(405);
    }

    @Test
    void 応答のヘッダーを付ける() {
        MvcTestResult result = get("/api/me/preferences", null);

        assertThat(result.getResponse().getHeader("Content-Security-Policy")).startsWith("default-src 'self'");
        assertThat(result.getResponse().getHeader("X-Frame-Options")).isEqualTo("DENY");
        assertThat(result.getResponse().getHeader("X-Content-Type-Options")).isEqualTo("nosniff");
        assertThat(result.getResponse().getHeader("Referrer-Policy")).isEqualTo("same-origin");
        assertThat(result.getResponse().getHeader("Cache-Control")).contains("no-store");
    }

    @Test
    void 公開するのは_ヘルスチェックだけ() {
        MvcTestResult health = get("/actuator/health", null);
        assertThat(health).hasStatusOk();
        assertThat(body(health)).isEqualTo("{\"status\":\"UP\"}");
        assertThat(get("/actuator/env", null)).hasStatus(401);
    }
}
