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
import cherry.mastersmith.auth.TokenService;
import cherry.mastersmith.auth.UserView;
import cherry.mastersmith.common.error.ApiException;
import cherry.mastersmith.common.error.ErrorCode;
import cherry.mastersmith.common.error.FieldError;
import cherry.mastersmith.user.PasswordPolicy;
import cherry.mastersmith.user.User;
import cherry.mastersmith.user.UserInput;
import cherry.mastersmith.user.UserRepository;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

/** 自分の設定とパスワード（USR-030・USR-031）。 */
@Service
class MyAccountService {

    record Preferences(String displayName, String language, String theme, String fontSize, String timeZone) {}

    record PasswordChange(String currentPassword, String newPassword, String newPasswordConfirmation) {
        @Override
        public String toString() {
            return "PasswordChange[***]";
        }
    }

    private static final Set<String> THEMES = Set.of("light", "dark", "system");
    private static final Set<String> FONT_SIZES = Set.of("sm", "md", "lg");

    private final UserRepository users;
    private final PasswordPolicy passwords;
    private final TokenService tokens;
    private final AuditService audit;
    private final TransactionTemplate transaction;

    MyAccountService(
            UserRepository users,
            PasswordPolicy passwords,
            TokenService tokens,
            AuditService audit,
            PlatformTransactionManager transactionManager) {
        this.users = users;
        this.passwords = passwords;
        this.tokens = tokens;
        this.audit = audit;
        this.transaction = new TransactionTemplate(transactionManager);
    }

    private User require(Long userId) {
        return users.findById(userId).orElseThrow(() -> new ApiException(ErrorCode.AUTHENTICATION_REQUIRED));
    }

    @Transactional(readOnly = true)
    UserView get(Long userId) {
        return UserView.of(require(userId));
    }

    /** 書いていない（null の）項目は変えない。 */
    @Transactional
    UserView update(Long userId, Preferences changes) {
        User user = require(userId);
        Preferences input = new Preferences(
                Objects.requireNonNullElse(changes.displayName(), user.getDisplayName()),
                Objects.requireNonNullElse(changes.language(), user.getLanguage()),
                Objects.requireNonNullElse(changes.theme(), user.getTheme()),
                Objects.requireNonNullElse(changes.fontSize(), user.getFontSize()),
                changes.timeZone() == null ? user.getTimeZone() : changes.timeZone());
        List<FieldError> errors = new ArrayList<>();
        String displayName = UserInput.displayName(input.displayName(), errors);
        UserInput.choice("language", input.language(), UserInput.LANGUAGES, errors);
        UserInput.choice("theme", input.theme(), THEMES, errors);
        UserInput.choice("fontSize", input.fontSize(), FONT_SIZES, errors);
        String timeZone = input.timeZone() == null || input.timeZone().isEmpty() ? null : input.timeZone();
        if (timeZone != null && !ZoneId.getAvailableZoneIds().contains(timeZone)) {
            errors.add(new FieldError("timeZone", FieldError.INVALID_VALUE));
        }
        if (!errors.isEmpty()) {
            throw ApiException.validation(errors);
        }
        if (!Objects.equals(user.getDisplayName(), displayName)) {
            // 見た目の設定は、監査に残すほどのことではない
            audit.success(AuditEntry.of(AuditType.USER_UPDATED, userId)
                    .target(user.getEmail())
                    .with("changed", List.of("displayName")));
        }
        user.setDisplayName(displayName);
        user.setLanguage(input.language());
        user.setTheme(input.theme());
        user.setFontSize(input.fontSize());
        user.setTimeZone(timeZone);
        return UserView.of(user);
    }

    /** すべての端末のログインを切り、操作している端末には新しいログインを渡す。 */
    TokenService.Issued changePassword(Long userId, PasswordChange input) {
        User current = require(userId);
        List<FieldError> errors = new ArrayList<>();
        if (input.currentPassword() == null || input.currentPassword().isEmpty()) {
            errors.add(new FieldError("currentPassword", FieldError.REQUIRED));
        } else if (!passwords.matches(input.currentPassword(), current.getPasswordHash())) {
            errors.add(new FieldError("currentPassword", FieldError.MISMATCH));
        }
        passwords.check("newPassword", input.newPassword(), input.newPasswordConfirmation(), errors);
        if (!errors.isEmpty()) {
            audit.failure(
                    AuditEntry.of(AuditType.PASSWORD_CHANGED, userId).target(current.getEmail()),
                    ErrorCode.VALIDATION_FAILED.name());
            throw ApiException.validation(errors);
        }
        String passwordHash = passwords.hash(input.newPassword());
        return transaction.execute(status -> {
            User user = users.lockById(userId).orElseThrow();
            if (!user.getPasswordHash().equals(current.getPasswordHash())) {
                // 照合している間に、ほかの端末で変わった
                throw ApiException.validation("currentPassword", FieldError.MISMATCH);
            }
            user.setPasswordHash(passwordHash);
            audit.success(AuditEntry.of(AuditType.PASSWORD_CHANGED, userId).target(current.getEmail()));
            tokens.revokeAll(userId);
            return tokens.issue(require(userId));
        });
    }
}
