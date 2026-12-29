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
package cherry.mastersmith.common.config;

import java.util.Map;
import java.util.regex.Pattern;
import org.springframework.boot.EnvironmentPostProcessor;
import org.springframework.boot.SpringApplication;
import org.springframework.core.env.ConfigurableEnvironment;
import org.springframework.core.env.MapPropertySource;

/**
 * {@code MS_OTLP_ENDPOINT} を設定したときだけ、トレースと指標の送り出しを有効にする（PLT-032）。
 *
 * <p>設定が無ければ何も足さないので、application.yaml に書いた「送らない」のままになる。
 */
public class TelemetryEnvironment implements EnvironmentPostProcessor {

    static final String NAME = "MS_OTLP_ENDPOINT";

    private static final Pattern URL = Pattern.compile("https?://[^\\s?#@]+");

    @Override
    public void postProcessEnvironment(ConfigurableEnvironment environment, SpringApplication application) {
        String endpoint = environment.getProperty(NAME, "").strip().replaceAll("/+$", "");
        if (endpoint.isEmpty()) {
            return;
        }
        if (!URL.matcher(endpoint).matches()) {
            throw new IllegalArgumentException(NAME + " は http か https の URL にしてください（例 http://localhost:14318）");
        }
        environment
                .getPropertySources()
                .addFirst(new MapPropertySource(
                        "telemetry",
                        Map.of(
                                "management.tracing.export.enabled",
                                true,
                                "management.opentelemetry.tracing.export.otlp.endpoint",
                                endpoint + "/v1/traces",
                                "management.otlp.metrics.export.enabled",
                                true,
                                "management.otlp.metrics.export.url",
                                endpoint + "/v1/metrics")));
    }
}
