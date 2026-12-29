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

import cherry.mastersmith.common.config.TelemetryEnvironment;
import cherry.mastersmith.support.ApiTest;
import io.micrometer.core.instrument.MeterRegistry;
import io.opentelemetry.sdk.logs.export.LogRecordExporter;
import io.opentelemetry.sdk.trace.export.SpanExporter;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.SpringApplication;
import org.springframework.context.ApplicationContext;
import org.springframework.mock.env.MockEnvironment;

/** 設定しなければ、外へは何も送らない（PLT-032）。 */
class TelemetryOffTest extends ApiTest {

    @Autowired
    private ApplicationContext context;

    @Test
    void 送り出す部品が_1つも動いていない() {
        assertThat(context.getBeansOfType(SpanExporter.class)).isEmpty();
        assertThat(context.getBeansOfType(LogRecordExporter.class)).isEmpty();
        assertThat(context.getBeansOfType(MeterRegistry.class).values())
                .isNotEmpty()
                .noneMatch(registry -> registry.getClass().getSimpleName().contains("Otlp"));
    }

    @Test
    void 送り先が_URL_でなければ_起動を止める() {
        MockEnvironment environment = new MockEnvironment().withProperty("MS_OTLP_ENDPOINT", "localhost:4317");
        assertThatThrownBy(() -> new TelemetryEnvironment()
                        .postProcessEnvironment(environment, new SpringApplication(Object.class)))
                .hasMessageContaining("MS_OTLP_ENDPOINT");
    }
}
