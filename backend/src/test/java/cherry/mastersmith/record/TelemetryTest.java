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

import cherry.mastersmith.support.TargetServer;
import com.sun.net.httpserver.HttpServer;
import io.opentelemetry.sdk.common.CompletableResultCode;
import io.opentelemetry.sdk.trace.data.SpanData;
import io.opentelemetry.sdk.trace.export.SpanExporter;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Queue;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.function.BooleanSupplier;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

/** {@code MS_OTLP_ENDPOINT} を設定したときの、トレースと指標（PLT-032）。 */
@Tag("container")
@ContextConfiguration(initializers = TargetServer.UsePostgreSql.class)
@Import(TelemetryTest.Recorder.class)
@TestPropertySource(
        properties = {
            "management.otlp.metrics.export.step=1s",
            "management.opentelemetry.tracing.export.schedule-delay=100ms",
        })
// 受け取る側を止めた後も、送り続けさせない
@DirtiesContext
class TelemetryTest extends RecordTest {

    /** 送られてきたもの。道ごとに、本文をつないだもの */
    private static final Map<String, String> RECEIVED = new ConcurrentHashMap<>();

    private static final HttpServer RECEIVER;

    // 環境変数と同じ道で読ませるため、アプリの設定を読む前に決めておく
    static {
        try {
            RECEIVER = HttpServer.create(new InetSocketAddress("localhost", 0), 0);
        } catch (IOException e) {
            throw new ExceptionInInitializerError(e);
        }
        RECEIVER.createContext("/", exchange -> {
            byte[] body = exchange.getRequestBody().readAllBytes();
            RECEIVED.merge(
                    exchange.getRequestURI().getPath(), new String(body, StandardCharsets.UTF_8), String::concat);
            exchange.sendResponseHeaders(200, -1);
            exchange.close();
        });
        RECEIVER.start();
        System.setProperty(
                "MS_OTLP_ENDPOINT", "http://localhost:" + RECEIVER.getAddress().getPort() + "/");
    }

    @AfterAll
    static void stop() {
        System.clearProperty("MS_OTLP_ENDPOINT");
        RECEIVER.stop(0);
    }

    @TestConfiguration
    static class Recorder {

        static final Queue<SpanData> SPANS = new ConcurrentLinkedQueue<>();

        @Bean
        SpanExporter recordingExporter() {
            return new SpanExporter() {
                @Override
                public CompletableResultCode export(Collection<SpanData> spans) {
                    SPANS.addAll(spans);
                    return CompletableResultCode.ofSuccess();
                }

                @Override
                public CompletableResultCode flush() {
                    return CompletableResultCode.ofSuccess();
                }

                @Override
                public CompletableResultCode shutdown() {
                    return CompletableResultCode.ofSuccess();
                }
            };
        }
    }

    private static void await(BooleanSupplier condition) throws InterruptedException {
        for (int i = 0; i < 100 && !condition.getAsBoolean(); i++) {
            Thread.sleep(100);
        }
        assertThat(condition.getAsBoolean()).isTrue();
    }

    /** 道の要求1件のトレースと、その中の対象DB の SQL。 */
    private static List<SpanData> sqlOf(String path) throws InterruptedException {
        await(() -> Recorder.SPANS.stream().anyMatch(span -> span.getName().contains(path)));
        SpanData root = Recorder.SPANS.stream()
                .filter(span -> span.getName().contains(path))
                .findFirst()
                .orElseThrow();
        return Recorder.SPANS.stream()
                .filter(span -> span.getTraceId().equals(root.getTraceId())
                        && span.getAttributes().toString().contains("db.query.text"))
                .toList();
    }

    @Test
    void 要求1件が_対象DB_の_SQL_までの1本のトレースになり_値は載らない() throws Exception {
        useDsl();
        grantAll();
        Object version = value(definition("orders"), "$.version");
        Map<String, Object> update = change("UPDATE", "orders", Map.of("id", "1"), Map.of("note", "秘密のメモ"));
        Map<String, Object> rejected =
                create(Map.of("status", "NEW", "customer_code", "C001", "amount", "7654321", "note", "秘密の追加"));
        Recorder.SPANS.clear();

        // 一覧
        MvcTestResult found = search("orders", condition("note", "EQ", "秘密の値"));
        assertThat(found).as(body(found)).hasStatusOk();
        assertThat(sqlOf("/records/search")).anySatisfy(span -> {
            assertThat(span.getName()).startsWith("SELECT");
            assertThat(span.getAttributes().toString()).contains("\"sales\".\"orders\"", "?");
        });

        // 反映。誤りは、文言ではなく番号だけを載せる（PostgreSQL の文言には、行の値が入る）
        Recorder.SPANS.clear();
        MvcTestResult failed = apply("orders", List.of(rejected), version);
        assertThat(failed.getResponse().getStatus()).as(body(failed)).isBetween(400, 499);
        assertThat(sqlOf("/records/apply").toString()).contains("INSERT", "SQLState 23514");
        MvcTestResult applied = apply("orders", List.of(update), version);
        assertThat(applied).as(body(applied)).hasStatusOk();

        // 本当に送られている
        await(() -> RECEIVED.getOrDefault("/v1/traces", "").contains("SQLState 23514"));
        await(() -> RECEIVED.getOrDefault("/v1/metrics", "").contains("ms.records.applied"));
        assertThat(RECEIVED.get("/v1/metrics"))
                .contains("http.server.requests", "hikaricp.connections", "ms.target.sql", "mastersmith");
        assertThat(RECEIVED.get("/v1/traces")).contains("db.query.text").doesNotContain("秘密", "7654321");
        assertThat(RECEIVED.get("/v1/metrics")).doesNotContain("秘密", "7654321");
    }
}
