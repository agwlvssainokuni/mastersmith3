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

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;

/** 招待（USR-010）。 */
@Entity
@Table(name = "invitations")
class Invitation {

    enum Status {
        PENDING,
        COMPLETED,
        CANCELLED,
        REPLACED
    }

    enum MailStatus {
        SENDING,
        SENT,
        FAILED
    }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, updatable = false, length = 254)
    private String email;

    /** 招待中の間だけ宛先を入れる。一意制約で、同じ宛先の招待中を1件に限る */
    @Column(length = 254)
    private String pendingEmail;

    @Column(nullable = false, updatable = false, length = 5)
    private String language;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 10)
    private Status status;

    @Column(nullable = false, length = 64)
    private String tokenHash;

    @Column(nullable = false)
    private Long invitedBy;

    @Column(nullable = false)
    private Instant invitedAt;

    @Column(nullable = false)
    private Instant expiresAt;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 10)
    private MailStatus mailStatus;

    protected Invitation() {}

    Invitation(String email, String language) {
        this.email = email;
        this.pendingEmail = email;
        this.language = language;
        this.status = Status.PENDING;
    }

    /** 新しいリンクにする。前のリンクは使えなくなる。 */
    void renew(String newTokenHash, Long userId, Instant now, Instant newExpiresAt) {
        this.tokenHash = newTokenHash;
        this.invitedBy = userId;
        this.invitedAt = now;
        this.expiresAt = newExpiresAt;
        this.mailStatus = MailStatus.SENDING;
    }

    /** 招待中を終える。 */
    void close(Status newStatus) {
        this.status = newStatus;
        this.pendingEmail = null;
    }

    /** 期限ちょうどは無効 */
    boolean isExpired(Instant now) {
        return !now.isBefore(expiresAt);
    }

    Long getId() {
        return id;
    }

    String getEmail() {
        return email;
    }

    String getLanguage() {
        return language;
    }

    Status getStatus() {
        return status;
    }

    Long getInvitedBy() {
        return invitedBy;
    }

    Instant getInvitedAt() {
        return invitedAt;
    }

    Instant getExpiresAt() {
        return expiresAt;
    }

    MailStatus getMailStatus() {
        return mailStatus;
    }
}
