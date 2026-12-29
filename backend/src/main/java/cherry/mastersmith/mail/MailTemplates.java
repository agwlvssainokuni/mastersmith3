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
package cherry.mastersmith.mail;

import cherry.mustache.MapPartialResolver;
import cherry.mustache.Mustache;
import cherry.mustache.MustacheException;
import cherry.mustache.Template;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;
import org.springframework.web.util.HtmlUtils;

/** メールのテンプレート（USR-040）。起動のときにすべて読み、壊れていれば起動を止める。 */
@Component
class MailTemplates {

    /** 描いたメール */
    record Rendered(String subject, String html, String text) {}

    private static final Pattern TITLE = Pattern.compile("<title>(.*?)</title>", Pattern.DOTALL);
    private static final Pattern BODY = Pattern.compile("<body[^>]*>(.*)</body>", Pattern.DOTALL);
    private static final String[] LANGUAGES = {"ja", "en"};

    private final Map<String, Template> templates = new HashMap<>();

    MailTemplates() {
        for (MailTemplate template : MailTemplate.values()) {
            for (String language : LANGUAGES) {
                String path = "mail/" + template.fileName() + "_" + language + ".html";
                templates.put(key(template, language), load(path));
            }
        }
    }

    private static Template load(String path) {
        try (InputStream in = new ClassPathResource(path).getInputStream()) {
            String source = new String(in.readAllBytes(), StandardCharsets.UTF_8);
            Matcher title = TITLE.matcher(source);
            if (!title.find()
                    || title.group(1).isBlank()
                    || !BODY.matcher(source).find()) {
                throw new IllegalStateException("メールのテンプレートに <title> か <body> がありません: " + path);
            }
            return Mustache.compile(source, new MapPartialResolver(Map.of()));
        } catch (IOException | MustacheException e) {
            throw new IllegalStateException("メールのテンプレートを読めません: " + path, e);
        }
    }

    private static String key(MailTemplate template, String language) {
        return template + "_" + language;
    }

    Rendered render(MailTemplate template, String language, Map<String, String> values) {
        // 描くだけでは出ない誤り（名前の書き間違い）は、値が空のまま送られることになるため、テストで確かめる
        String html = templates.get(key(template, language)).render(values);
        Matcher title = TITLE.matcher(html);
        Matcher body = BODY.matcher(html);
        if (!title.find() || !body.find()) {
            throw new IllegalStateException("描いたメールに <title> か <body> がありません: " + template);
        }
        return new Rendered(oneLine(HtmlUtils.htmlUnescape(title.group(1))), html, toText(body.group(1)));
    }

    /** 件名に改行を入れさせない。 */
    private static String oneLine(String value) {
        return value.replaceAll("\\s+", " ").strip();
    }

    /** 文字だけの本文。リンクの先は本文にも書いてあるため、タグを外すだけでよい。 */
    private static String toText(String body) {
        String text = body.replaceAll("\\s*\\n\\s*", "")
                .replaceAll("(?i)<br\\s*/?>", "\n")
                .replaceAll("(?i)</(p|h[1-6]|li|div)>", "\n\n")
                .replaceAll("<[^>]+>", "");
        return HtmlUtils.htmlUnescape(text).replaceAll("\n{3,}", "\n\n").strip() + "\n";
    }
}
