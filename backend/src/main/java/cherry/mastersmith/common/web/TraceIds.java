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
package cherry.mastersmith.common.web;

import io.micrometer.tracing.Span;
import io.micrometer.tracing.Tracer;
import io.micrometer.tracing.handler.TracingObservationHandler.TracingContext;
import jakarta.servlet.http.HttpServletRequest;
import java.util.Optional;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.ServerHttpObservationFilter;

/** 今の要求の追跡の番号（PLT-030）。ログ・エラー応答・監査で同じ値を使う。 */
@Component
public class TraceIds {

    private final Tracer tracer;

    TraceIds(Tracer tracer) {
        this.tracer = tracer;
    }

    public Optional<String> current() {
        Span span = tracer.currentSpan();
        return span == null ? Optional.empty() : Optional.of(span.context().traceId());
    }

    /** 要求の番号。記録の範囲を出た後（エラーの応答を作り直すとき）でも分かる。 */
    public Optional<String> of(HttpServletRequest request) {
        return current()
                .or(() -> ServerHttpObservationFilter.findObservationContext(request)
                        .map(context -> context.<TracingContext>get(TracingContext.class))
                        .map(TracingContext::getSpan)
                        .map(span -> span.context().traceId()));
    }
}
