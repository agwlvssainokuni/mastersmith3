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

import cherry.mastersmith.account.Invitation.MailStatus;
import cherry.mastersmith.account.Invitation.Status;
import cherry.mastersmith.audit.AuditEntry;
import cherry.mastersmith.audit.AuditService;
import cherry.mastersmith.audit.AuditType;
import cherry.mastersmith.common.config.AppProperties;
import cherry.mastersmith.common.error.ApiException;
import cherry.mastersmith.common.error.FieldError;
import cherry.mastersmith.common.security.OpaqueTokens;
import cherry.mastersmith.common.web.PageView;
import cherry.mastersmith.mail.Durations;
import cherry.mastersmith.mail.MailService;
import cherry.mastersmith.mail.MailTemplate;
import cherry.mastersmith.user.Emails;
import cherry.mastersmith.user.User;
import cherry.mastersmith.user.UserInput;
import cherry.mastersmith.user.UserRepository;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

/** 招待（USR-011・USR-012）。招待を確定した後に、内部DB の接続を持たずにメールを送る。 */
@Service
class InvitationService {

    record InvitationView(
            long id,
            String email,
            String language,
            String invitedBy,
            Instant invitedAt,
            Instant expiresAt,
            boolean expired,
            MailStatus mailStatus) {}

    /** 確定した招待と、メールにだけ書くリンクの値 */
    private record Prepared(Long id, String email, String language, String inviter, String token) {}

    private final InvitationRepository repository;
    private final UserRepository users;
    private final MailService mail;
    private final AuditService audit;
    private final TransactionTemplate transaction;
    private final AppProperties properties;
    private final Clock clock;

    InvitationService(
            InvitationRepository repository,
            UserRepository users,
            MailService mail,
            AuditService audit,
            PlatformTransactionManager transactionManager,
            AppProperties properties,
            Clock clock) {
        this.repository = repository;
        this.users = users;
        this.mail = mail;
        this.audit = audit;
        this.transaction = new TransactionTemplate(transactionManager);
        this.properties = properties;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    PageView<InvitationView> list(int page) {
        Page<Invitation> found = repository.findByStatus(
                Status.PENDING,
                PageView.request(page, Sort.by("invitedAt", "id").descending()));
        Map<Long, User> inviters = users
                .findAllById(found.map(Invitation::getInvitedBy).toSet())
                .stream()
                .collect(Collectors.toMap(User::getId, Function.identity()));
        Instant now = clock.instant();
        return PageView.of(
                found,
                i -> new InvitationView(
                        i.getId(),
                        i.getEmail(),
                        i.getLanguage(),
                        inviters.get(i.getInvitedBy()).getDisplayName(),
                        i.getInvitedAt(),
                        i.getExpiresAt(),
                        i.isExpired(now),
                        i.getMailStatus()));
    }

    /** @return メールを送れたか */
    boolean invite(String rawEmail, String language, Long actorUserId) {
        AuditEntry entry =
                AuditEntry.of(AuditType.INVITATION_ISSUED, actorUserId).target(Emails.normalize(rawEmail));
        return audit.recordFailure(entry, () -> issue(rawEmail, language, actorUserId));
    }

    private boolean issue(String rawEmail, String language, Long actorUserId) {
        List<FieldError> errors = new ArrayList<>();
        String email = UserInput.email(rawEmail, errors);
        UserInput.choice("language", language, UserInput.LANGUAGES, errors);
        if (!errors.isEmpty()) {
            throw ApiException.validation(errors);
        }
        mail.requireConfigured();
        try {
            return send(transaction.execute(status -> create(email, language, actorUserId)));
        } catch (DataIntegrityViolationException e) {
            // 同じ宛先への招待が、同時に確定した
            throw ApiException.conflict("ALREADY_INVITED");
        }
    }

    private Prepared create(String email, String language, Long actorUserId) {
        if (users.findByEmail(email).isPresent()) {
            throw ApiException.conflict("EMAIL_REGISTERED");
        }
        repository.lockPending(email).ifPresent(previous -> {
            if (!previous.isExpired(clock.instant())) {
                throw ApiException.conflict("ALREADY_INVITED");
            }
            previous.close(Status.REPLACED);
            // 宛先の一意制約を空けてから、新しい招待を入れる
            repository.flush();
        });
        Prepared prepared = renew(new Invitation(email, language), actorUserId);
        audit.success(AuditEntry.of(AuditType.INVITATION_ISSUED, actorUserId)
                .target(email)
                .with("language", language));
        return prepared;
    }

    boolean resend(Long id, Long actorUserId) {
        return send(transaction.execute(status -> {
            Invitation invitation = require(id);
            AuditEntry entry =
                    AuditEntry.of(AuditType.INVITATION_RESENT, actorUserId).target(invitation.getEmail());
            audit.recordFailure(entry, () -> {
                mail.requireConfigured();
                requirePending(invitation);
            });
            audit.success(entry);
            return renew(invitation, actorUserId);
        }));
    }

    private Prepared renew(Invitation invitation, Long actorUserId) {
        String token = OpaqueTokens.create();
        Instant now = clock.instant();
        invitation.renew(
                OpaqueTokens.hash(token),
                actorUserId,
                now,
                now.plus(properties.account().invitationValidity()));
        repository.save(invitation);
        String inviter = users.findById(actorUserId).orElseThrow().getDisplayName();
        return new Prepared(invitation.getId(), invitation.getEmail(), invitation.getLanguage(), inviter, token);
    }

    private boolean send(Prepared prepared) {
        boolean sent = mail.send(
                MailTemplate.INVITATION,
                prepared.language(),
                prepared.email(),
                Map.of(
                        "invitedBy", prepared.inviter(),
                        "url", properties.baseUrl() + "/register#token=" + prepared.token(),
                        "validity", Durations.format(properties.account().invitationValidity(), prepared.language())));
        transaction.executeWithoutResult(status -> repository.setMailStatus(
                prepared.id(), OpaqueTokens.hash(prepared.token()), sent ? MailStatus.SENT : MailStatus.FAILED));
        return sent;
    }

    @Transactional
    void cancel(Long id, Long actorUserId) {
        Invitation invitation = require(id);
        AuditEntry entry =
                AuditEntry.of(AuditType.INVITATION_CANCELLED, actorUserId).target(invitation.getEmail());
        audit.recordFailure(entry, () -> requirePending(invitation));
        invitation.close(Status.CANCELLED);
        audit.success(entry);
    }

    private Invitation require(Long id) {
        return repository.lockById(id).orElseThrow(ApiException::notFound);
    }

    private static void requirePending(Invitation invitation) {
        if (invitation.getStatus() != Status.PENDING) {
            throw ApiException.conflict("NOT_PENDING");
        }
    }
}
