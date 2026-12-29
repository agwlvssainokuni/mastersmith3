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
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import cherry.mastersmith.MasterSmithApplication;
import cherry.mastersmith.user.UserRepository;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.context.ConfigurableApplicationContext;

/** 本物のサーバーとして起動して確かめること。 */
@ExtendWith(OutputCaptureExtension.class)
class StartupTest {

    private static final String KEY = Base64.getEncoder().encodeToString(new byte[32]);

    @TempDir
    Path directory;

    private ConfigurableApplicationContext start(String... more) {
        List<String> arguments = new ArrayList<>(List.of(
                "--server.port=0",
                "--MS_DB_URL=jdbc:h2:file:" + directory.resolve("data/mastersmith"),
                "--MS_JWT_SECRET=" + KEY,
                "--MS_INITIAL_ADMIN_EMAIL=" + "a".repeat(120) + "@example.com",
                "--MS_INITIAL_ADMIN_PASSWORD=correct horse battery"));
        arguments.addAll(List.of(more));
        return new SpringApplicationBuilder(MasterSmithApplication.class).run(arguments.toArray(String[]::new));
    }

    /** PLT-020・AUT-020 */
    @Test
    void ファイルの_H2_ができ_もう一度起動しても_同じ内容で動く() {
        try (ConfigurableApplicationContext context = start()) {
            assertThat(context.getBean(UserRepository.class).count()).isEqualTo(1);
        }
        assertThat(Files.exists(directory.resolve("data/mastersmith.mv.db"))).isTrue();
        try (ConfigurableApplicationContext context = start()) {
            assertThat(context.getBean(UserRepository.class).count()).isEqualTo(1);
        }
    }

    /** COM-002。MockMvc は、コントローラーに届く前の失敗の応答を作らない */
    @Test
    void コントローラーに届かない失敗も_同じ形で返す() throws Exception {
        try (ConfigurableApplicationContext context = start();
                HttpClient client = HttpClient.newHttpClient()) {
            String base = "http://localhost:" + context.getEnvironment().getProperty("local.server.port");
            HttpResponse<String> rejected = client.send(
                    HttpRequest.newBuilder(URI.create(base + "/api/me;x=1"))
                            .header("Accept-Language", "en")
                            .build(),
                    HttpResponse.BodyHandlers.ofString());
            assertThat(rejected.statusCode()).isEqualTo(400);
            assertThat(rejected.headers().firstValue("Content-Type")).hasValue("application/problem+json");
            assertThat(rejected.body()).contains("\"code\":\"MALFORMED_REQUEST\"", "traceId");
        }
    }

    /** PLT-010 */
    @Test
    void 読めない設定は_名前と直し方だけを出して止める(CapturedOutput output) {
        assertThatThrownBy(() -> start("--MS_ACCESS_TOKEN_TTL=secret-value")).isNotNull();
        assertThat(output).contains("MS_ACCESS_TOKEN_TTL の値を読めません。長さは").doesNotContain("secret-value");
        assertThatThrownBy(() -> start("--MS_TARGET_PORT=secret-value")).isNotNull();
        assertThat(output).contains("MS_TARGET_PORT の値を読めません。整数").doesNotContain("secret-value");
        assertThatThrownBy(() -> start("--MS_PASSWORD_RESET_VALIDITY=30s")).isNotNull();
        assertThat(output).contains("MS_PASSWORD_RESET_VALIDITY は 1 分以上にしてください");
    }
}
