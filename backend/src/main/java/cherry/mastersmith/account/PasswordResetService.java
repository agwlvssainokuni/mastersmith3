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
package cherry.mastersmith.account;

import cherry.mastersmith.audit.AuditEntry;
import cherry.mastersmith.audit.AuditService;
import cherry.mastersmith.audit.AuditType;
import cherry.mastersmith.auth.LoginLocks;
import cherry.mastersmith.auth.TokenService;
import cherry.mastersmith.common.config.AppProperties;
import cherry.mastersmith.common.error.ApiException;
import cherry.mastersmith.common.error.FieldError;
import cherry.mastersmith.common.security.OpaqueTokens;
import cherry.mastersmith.mail.Durations;
import cherry.mastersmith.mail.MailService;
import cherry.mastersmith.mail.MailTemplate;
import cherry.mastersmith.user.PasswordPolicy;
import cherry.mastersmith.user.User;
import cherry.mastersmith.user.UserInput;
import cherry.mastersmith.user.UserRepository;
import java.time.Clock;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.DisposableBean;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/** パスワードを忘れたときの再設定（USR-032）。 */
@Service
class PasswordResetService implements DisposableBean {

    record ResetRequest(String token, String password, String passwordConfirmation) {
        @Override
        public String toString() {
            return "ResetRequest[***]";
        }
    }

    private static final Logger log = LoggerFactory.getLogger(PasswordResetService.class);

    private final PasswordResetRepository repository;
    private final UserRepository users;
    private final PasswordPolicy passwords;
    private final LoginLocks locks;
    private final TokenService tokens;
    private final MailService mail;
    private final AuditService audit;
    private final TransactionTemplate transaction;
    private final AppProperties properties;
    private final Clock clock;
    private final ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor();

    PasswordResetService(
            PasswordResetRepository repository,
            UserRepository users,
            PasswordPolicy passwords,
            LoginLocks locks,
            TokenService tokens,
            MailService mail,
            AuditService audit,
            PlatformTransactionManager transactionManager,
            AppProperties properties,
            Clock clock) {
        this.repository = repository;
        this.users = users;
        this.passwords = passwords;
        this.locks = locks;
        this.tokens = tokens;
        this.mail = mail;
        this.audit = audit;
        this.transaction = new TransactionTemplate(transactionManager);
        this.properties = properties;
        this.clock = clock;
    }

    /** 応答の内容からも、かかる時間からも、利用者がいるかが分からないよう、調べるところから裏で行う。 */
    void request(String rawEmail) {
        List<FieldError> errors = new ArrayList<>();
        String email = UserInput.email(rawEmail, errors);
        if (!errors.isEmpty()) {
            throw ApiException.validation(errors);
        }
        mail.requireConfigured();
        executor.execute(() -> {
            try {
                sendLink(email);
            } catch (RuntimeException e) {
                log.error("パスワードの再設定のメールを送れませんでした", e);
            }
        });
    }

    private void sendLink(String email) {
        String token = OpaqueTokens.create();
        Duration validity = properties.account().passwordResetValidity();
        Optional<User> target = transaction.execute(status -> {
            Optional<User> user = users.findByEmail(email).filter(found -> !found.isSuspended());
            user.ifPresent(found -> {
                PasswordReset reset =
                        repository.findById(found.getId()).orElseGet(() -> new PasswordReset(found.getId()));
                reset.renew(OpaqueTokens.hash(token), clock.instant().plus(validity));
                repository.save(reset);
            });
            return user;
        });
        target.ifPresent(user -> mail.send(
                MailTemplate.PASSWORD_RESET,
                user.getLanguage(),
                user.getEmail(),
                Map.of(
                        "url",
                        properties.baseUrl() + "/password-reset#token=" + token,
                        "validity",
                        Durations.format(validity, user.getLanguage()))));
    }

    void verify(String token) {
        requireValid(repository.findByTokenHash(OpaqueTokens.hash(nonNull(token))));
    }

    void complete(ResetRequest request) {
        String tokenHash = OpaqueTokens.hash(nonNull(request.token()));
        requireValid(repository.findByTokenHash(tokenHash));
        List<FieldError> errors = new ArrayList<>();
        passwords.check("password", request.password(), request.passwordConfirmation(), errors);
        if (!errors.isEmpty()) {
            throw ApiException.validation(errors);
        }
        String passwordHash = passwords.hash(request.password());
        transaction.executeWithoutResult(status -> {
            PasswordReset reset = requireValid(repository.lockByTokenHash(tokenHash));
            reset.use(clock.instant());
            User user = users.lockById(reset.getUserId()).orElseThrow();
            user.setPasswordHash(passwordHash);
            locks.reset(user.getId());
            audit.success(AuditEntry.of(AuditType.PASSWORD_RESET, user.getId()).target(user.getEmail()));
            // 一括の更新は、それまでの変更を書き出してから永続化の状態を空にするため、最後に行う
            tokens.revokeAll(user.getId());
        });
    }

    private PasswordReset requireValid(Optional<PasswordReset> found) {
        String reason = found.map(this::invalidReason).orElse("UNKNOWN_LINK");
        if (!reason.isEmpty()) {
            audit.failure(
                    AuditEntry.of(
                            AuditType.PASSWORD_RESET,
                            found.map(PasswordReset::getUserId).orElse(null)),
                    reason);
            throw ApiException.notFound();
        }
        return found.orElseThrow();
    }

    private String invalidReason(PasswordReset reset) {
        if (reset.isUsed()) {
            return "ALREADY_USED";
        }
        if (reset.isExpired(clock.instant())) {
            return "EXPIRED";
        }
        return users.findById(reset.getUserId()).orElseThrow().isSuspended() ? "SUSPENDED" : "";
    }

    private static String nonNull(String token) {
        return token == null ? "" : token;
    }

    @Override
    public void destroy() {
        executor.close();
    }
}
