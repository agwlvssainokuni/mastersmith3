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

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import cherry.mastersmith.common.config.AppProperties;
import com.icegreen.greenmail.junit5.GreenMailExtension;
import com.icegreen.greenmail.util.ServerSetup;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.springframework.mail.MailSendException;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSenderImpl;

/** メールの通信の暗号化（USR-040）。 */
class MailSenderTest {

    @RegisterExtension
    static final GreenMailExtension SERVER =
            new GreenMailExtension(new ServerSetup(0, "127.0.0.1", ServerSetup.PROTOCOL_SMTPS));

    private static JavaMailSenderImpl sender(boolean starttls, boolean ssl) {
        return MailService.createSender(new AppProperties.Mail(
                "127.0.0.1", SERVER.getSmtps().getPort(), "", "", starttls, ssl, "noreply@example.com", "MasterSmith"));
    }

    private static SimpleMailMessage message() {
        SimpleMailMessage message = new SimpleMailMessage();
        message.setFrom("noreply@example.com");
        message.setTo("hanako@example.com");
        message.setText("本文");
        return message;
    }

    @Test
    void SMTPS_で送れ_相手の証明書を確かめる() {
        JavaMailSenderImpl sender = sender(false, true);

        // テストのサーバーの証明書は、だれも保証していない
        assertThatThrownBy(() -> sender.send(message())).isInstanceOf(MailSendException.class);
        assertThat(SERVER.getReceivedMessages()).isEmpty();

        JavaMailSenderImpl trusting = sender(false, true);
        trusting.getJavaMailProperties().put("mail.smtps.ssl.trust", "*");
        trusting.getJavaMailProperties().put("mail.smtps.ssl.checkserveridentity", "false");
        trusting.send(message());
        assertThat(SERVER.getReceivedMessages()).hasSize(1);
    }

    @Test
    void 暗号化の方式を2つ選んだら_起動を止める() {
        assertThatThrownBy(() -> sender(true, true)).hasMessageContaining("MS_SMTP_SSL");
    }
}
