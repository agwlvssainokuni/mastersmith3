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

import cherry.mastersmith.account.Invitation.Status;
import cherry.mastersmith.audit.AuditEntry;
import cherry.mastersmith.audit.AuditService;
import cherry.mastersmith.audit.AuditType;
import cherry.mastersmith.common.error.ApiException;
import cherry.mastersmith.common.error.FieldError;
import cherry.mastersmith.common.security.OpaqueTokens;
import cherry.mastersmith.user.PasswordPolicy;
import cherry.mastersmith.user.User;
import cherry.mastersmith.user.UserInput;
import cherry.mastersmith.user.UserRepository;
import java.time.Clock;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/** 招待のリンクからの登録（USR-014）。 */
@Service
class RegistrationService {

    record InvitedView(String email, String language) {}

    record RegistrationRequest(
            String token, String displayName, String password, String passwordConfirmation, String language) {
        @Override
        public String toString() {
            return "RegistrationRequest[***]";
        }
    }

    private final InvitationRepository invitations;
    private final UserRepository users;
    private final PasswordPolicy passwords;
    private final AuditService audit;
    private final TransactionTemplate transaction;
    private final Clock clock;

    RegistrationService(
            InvitationRepository invitations,
            UserRepository users,
            PasswordPolicy passwords,
            AuditService audit,
            PlatformTransactionManager transactionManager,
            Clock clock) {
        this.invitations = invitations;
        this.users = users;
        this.passwords = passwords;
        this.audit = audit;
        this.transaction = new TransactionTemplate(transactionManager);
        this.clock = clock;
    }

    /** 有効なリンクかを確かめる。招待は使わない。 */
    InvitedView verify(String token) {
        Invitation invitation = requireValid(invitations.findByTokenHash(OpaqueTokens.hash(nonNull(token))));
        return new InvitedView(invitation.getEmail(), invitation.getLanguage());
    }

    void complete(RegistrationRequest request) {
        String tokenHash = OpaqueTokens.hash(nonNull(request.token()));
        requireValid(invitations.findByTokenHash(tokenHash));
        List<FieldError> errors = new ArrayList<>();
        String displayName = UserInput.displayName(request.displayName(), errors);
        passwords.check("password", request.password(), request.passwordConfirmation(), errors);
        UserInput.choice("language", request.language(), UserInput.LANGUAGES, errors);
        if (!errors.isEmpty()) {
            throw ApiException.validation(errors);
        }
        // ハッシュは時間がかかるため、招待の行を排他する前に作る
        String passwordHash = passwords.hash(request.password());
        transaction.executeWithoutResult(status -> {
            Invitation invitation = requireValid(invitations.lockByTokenHash(tokenHash));
            User user = users.save(
                    new User(invitation.getEmail(), displayName, passwordHash, request.language(), clock.instant()));
            invitation.close(Status.COMPLETED);
            audit.success(AuditEntry.of(AuditType.REGISTRATION_COMPLETED, user.getId())
                    .target(user.getEmail()));
        });
    }

    /** 使えない理由は監査にだけ残し、応答はどれも同じ 404 にする。 */
    private Invitation requireValid(Optional<Invitation> found) {
        String reason = found.map(this::invalidReason).orElse("UNKNOWN_LINK");
        if (!reason.isEmpty()) {
            audit.failure(
                    AuditEntry.of(AuditType.REGISTRATION_COMPLETED, null)
                            .target(found.map(Invitation::getEmail).orElse(null)),
                    reason);
            throw ApiException.notFound();
        }
        return found.orElseThrow();
    }

    /** @return 使えない理由。使えるなら空の文字 */
    private String invalidReason(Invitation invitation) {
        return switch (invitation.getStatus()) {
            case COMPLETED -> "ALREADY_USED";
            case CANCELLED -> "CANCELLED";
            case REPLACED -> "REPLACED";
            case PENDING -> {
                if (invitation.isExpired(clock.instant())) {
                    yield "EXPIRED";
                }
                yield users.findByEmail(invitation.getEmail()).isPresent() ? "EMAIL_REGISTERED" : "";
            }
        };
    }

    private static String nonNull(String token) {
        return token == null ? "" : token;
    }
}
