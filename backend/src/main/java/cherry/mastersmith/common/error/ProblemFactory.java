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
package cherry.mastersmith.common.error;

import cherry.mastersmith.common.web.TraceIds;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.springframework.context.MessageSource;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.LocaleResolver;
import tools.jackson.databind.ObjectMapper;

/** エラー応答の本文を作る（COM-002）。 */
@Component
public class ProblemFactory {

    private final MessageSource messages;
    private final LocaleResolver localeResolver;
    private final TraceIds traceIds;
    private final ObjectMapper objectMapper;

    ProblemFactory(
            MessageSource messages, LocaleResolver localeResolver, TraceIds traceIds, ObjectMapper objectMapper) {
        this.messages = messages;
        this.localeResolver = localeResolver;
        this.traceIds = traceIds;
        this.objectMapper = objectMapper;
    }

    public Map<String, Object> create(
            HttpServletRequest request, ErrorCode code, List<FieldError> fieldErrors, Map<String, Object> details) {
        Locale locale = localeResolver.resolveLocale(request);
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("title", messages.getMessage(code.messageKey("title"), null, locale));
        body.put("status", code.status().value());
        String detail = messages.getMessage(code.messageKey("detail"), null, locale);
        // 理由ごとの説明があれば、それを使う（例 error.conflict.last_admin.detail）
        body.put(
                "detail",
                details.get("reason") instanceof String reason
                        ? messages.getMessage(
                                code.messageKey(reason.toLowerCase(Locale.ROOT) + ".detail"), null, detail, locale)
                        : detail);
        body.put("code", code.name());
        traceIds.of(request).ifPresent(id -> body.put("traceId", id));
        if (!fieldErrors.isEmpty()) {
            body.put("fieldErrors", fieldErrors);
        }
        details.forEach(body::putIfAbsent);
        return body;
    }

    /** コントローラーの外（認証のフィルターなど）で応答を書く。 */
    public void write(HttpServletRequest request, HttpServletResponse response, ErrorCode code) throws IOException {
        response.setStatus(code.status().value());
        response.setContentType(MediaType.APPLICATION_PROBLEM_JSON_VALUE);
        objectMapper.writeValue(response.getOutputStream(), create(request, code, List.of(), Map.of()));
    }
}
