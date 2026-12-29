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

import cherry.mastersmith.common.config.AppProperties;
import cherry.mastersmith.common.error.ApiException;
import cherry.mastersmith.common.error.ErrorCode;
import jakarta.mail.MessagingException;
import jakarta.mail.internet.MimeMessage;
import java.io.UnsupportedEncodingException;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.Properties;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.mail.MailException;
import org.springframework.mail.javamail.JavaMailSenderImpl;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.stereotype.Service;

/** メールを送る（USR-040）。内部DB のトランザクションの外で呼ぶ。 */
@Service
public class MailService {

    private static final Logger log = LoggerFactory.getLogger(MailService.class);

    private final AppProperties.Mail properties;
    private final MailTemplates templates;
    private final JavaMailSenderImpl sender;

    MailService(AppProperties properties, MailTemplates templates) {
        this.properties = properties.mail();
        this.templates = templates;
        this.sender = this.properties.configured() ? createSender(this.properties) : null;
    }

    static JavaMailSenderImpl createSender(AppProperties.Mail mail) {
        JavaMailSenderImpl sender = new JavaMailSenderImpl();
        sender.setHost(mail.host());
        sender.setPort(mail.port());
        // SMTPS は、つないだ始めから暗号化する
        String protocol = mail.ssl() ? "smtps" : "smtp";
        sender.setProtocol(protocol);
        String prefix = "mail." + protocol + ".";
        sender.setDefaultEncoding(StandardCharsets.UTF_8.name());
        Properties settings = sender.getJavaMailProperties();
        settings.put(prefix + "connectiontimeout", "5000");
        settings.put(prefix + "timeout", "10000");
        settings.put(prefix + "writetimeout", "10000");
        if (mail.username() != null && !mail.username().isEmpty()) {
            sender.setUsername(mail.username());
            sender.setPassword(mail.password());
            settings.put(prefix + "auth", "true");
        }
        if (mail.starttls()) {
            // 相手が対応していなければ、平文で続けずに失敗させる
            settings.put("mail.smtp.starttls.enable", "true");
            settings.put("mail.smtp.starttls.required", "true");
        }
        if (mail.ssl() || mail.starttls()) {
            settings.put(prefix + "ssl.checkserveridentity", "true");
        }
        return sender;
    }

    /** メールの設定が無ければ 503 にする。 */
    public void requireConfigured() {
        if (sender == null) {
            throw new ApiException(ErrorCode.MAIL_NOT_CONFIGURED);
        }
    }

    /** @return 送れたか。理由は、宛先と中身を伏せてログに出す */
    public boolean send(MailTemplate template, String language, String to, Map<String, String> values) {
        requireConfigured();
        try {
            MailTemplates.Rendered rendered = templates.render(template, language, values);
            MimeMessage message = sender.createMimeMessage();
            MimeMessageHelper helper = new MimeMessageHelper(message, true, StandardCharsets.UTF_8.name());
            helper.setFrom(properties.from(), properties.fromName());
            helper.setTo(to);
            helper.setSubject(rendered.subject());
            helper.setText(rendered.text(), rendered.html());
            sender.send(message);
            return true;
        } catch (MailException | MessagingException | UnsupportedEncodingException e) {
            // 例外の文言には宛先が入ることがあるため、種類だけを出す
            Throwable cause = e.getCause() == null ? e : e.getCause();
            log.warn("メールを送れませんでした: {} {}", template, cause.getClass().getSimpleName());
            return false;
        }
    }
}
