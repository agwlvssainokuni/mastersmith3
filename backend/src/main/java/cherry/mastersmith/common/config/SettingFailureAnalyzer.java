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

import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.springframework.boot.context.properties.bind.BindException;
import org.springframework.boot.diagnostics.AbstractFailureAnalyzer;
import org.springframework.boot.diagnostics.FailureAnalysis;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;

/**
 * 設定の誤りで起動できないときの説明（PLT-010）。
 *
 * <p>標準の説明は、入れた値をそのまま出す。鍵を違う設定に入れた、というときにログに残ってしまうため、名前と直し方だけを出す。
 */
@Order(Ordered.HIGHEST_PRECEDENCE)
class SettingFailureAnalyzer extends AbstractFailureAnalyzer<BindException> {

    /** application.yaml での書き方（{@code ${MS_…:既定値}}） */
    private static final Pattern VARIABLE = Pattern.compile("\\$\\{(MS_[A-Z_]+)");

    private static final String ACTION = "値を直してから、もう一度起動してください。設定の一覧は docs/spec/01-platform.md の PLT-011 にあります。";

    @Override
    protected FailureAnalysis analyze(Throwable rootFailure, BindException cause) {
        for (Throwable e = cause; e != null; e = e.getCause()) {
            if (e instanceof IllegalArgumentException
                    && e.getMessage() != null
                    && e.getMessage().startsWith("MS_")) {
                return new FailureAnalysis(e.getMessage(), ACTION, cause);
            }
        }
        return new FailureAnalysis(
                nameOf(cause) + " の値を読めません。"
                        + example(cause.getTarget().getType().resolve()),
                ACTION,
                cause);
    }

    private static String nameOf(BindException cause) {
        if (cause.getProperty() != null && cause.getProperty().getValue() instanceof CharSequence raw) {
            Matcher matcher = VARIABLE.matcher(raw);
            if (matcher.find()) {
                return matcher.group(1);
            }
        }
        return cause.getName().toString();
    }

    private static String example(Class<?> type) {
        return switch (type == null ? "" : type.getSimpleName()) {
            case "Duration" -> "長さは 30s・10m・24h のように書いてください。";
            case "DataSize" -> "大きさは 500KB・5MB のように書いてください。";
            case "int", "Integer", "long", "Long" -> "整数で書いてください。";
            case "boolean", "Boolean" -> "true か false で書いてください。";
            default -> "";
        };
    }
}
