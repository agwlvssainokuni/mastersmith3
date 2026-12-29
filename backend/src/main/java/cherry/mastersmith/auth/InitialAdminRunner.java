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
package cherry.mastersmith.auth;

import cherry.mastersmith.common.config.AppProperties;
import cherry.mastersmith.user.Emails;
import cherry.mastersmith.user.PasswordPolicy;
import cherry.mastersmith.user.User;
import cherry.mastersmith.user.UserInput;
import cherry.mastersmith.user.UserRepository;
import java.time.Clock;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/** 初期管理者を作る（AUT-020）。有効な管理者が1人もいないときは、設定の利用者を管理者に戻す。 */
@Component
class InitialAdminRunner implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(InitialAdminRunner.class);

    private final UserRepository users;
    private final LoginAttemptRepository attempts;
    private final TokenService tokens;
    private final PasswordPolicy passwords;
    private final AppProperties.Auth properties;
    private final Clock clock;

    InitialAdminRunner(
            UserRepository users,
            LoginAttemptRepository attempts,
            TokenService tokens,
            PasswordPolicy passwords,
            AppProperties properties,
            Clock clock) {
        this.users = users;
        this.attempts = attempts;
        this.tokens = tokens;
        this.passwords = passwords;
        this.properties = properties.auth();
        this.clock = clock;
    }

    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        String email = Emails.normalize(properties.initialAdminEmail());
        String password = properties.initialAdminPassword();
        if (email.isEmpty() && (password == null || password.isEmpty())) {
            return;
        }
        if (!Emails.isValid(email)) {
            log.warn("初期管理者を作りません。MS_INITIAL_ADMIN_EMAIL の形が正しくありません");
            return;
        }
        Optional<String> error = passwords.check(password);
        if (error.isPresent()) {
            log.warn("初期管理者を作りません。MS_INITIAL_ADMIN_PASSWORD が決まりに合いません（{}）", error.get());
            return;
        }
        Optional<User> found = users.findByEmail(email);
        if (found.isEmpty()) {
            String name = email.length() > UserInput.MAX_NAME ? email.substring(0, UserInput.MAX_NAME) : email;
            User user = new User(email, name, passwords.hash(password), "ja", clock.instant());
            user.setAdmin(true);
            users.save(user);
            log.info("初期管理者を作りました: {}", Emails.mask(email));
        } else if (!users.existsByAdminTrueAndSuspendedFalse()) {
            User user = found.get();
            user.setAdmin(true);
            user.setSuspended(false);
            user.setPasswordHash(passwords.hash(password));
            attempts.findById(user.getId()).ifPresent(LoginAttempt::reset);
            tokens.revokeAll(user.getId());
            log.warn("有効な管理者がいないため、設定の利用者を管理者に戻しました: {}", Emails.mask(email));
        }
    }
}
