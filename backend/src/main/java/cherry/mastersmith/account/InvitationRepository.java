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
import jakarta.persistence.LockModeType;
import java.time.Instant;
import java.util.Optional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

interface InvitationRepository extends JpaRepository<Invitation, Long> {

    Page<Invitation> findByStatus(Status status, Pageable pageable);

    Optional<Invitation> findByTokenHash(String tokenHash);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select i from Invitation i where i.pendingEmail = :email")
    Optional<Invitation> lockPending(String email);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select i from Invitation i where i.id = :id")
    Optional<Invitation> lockById(Long id);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select i from Invitation i where i.tokenHash = :tokenHash")
    Optional<Invitation> lockByTokenHash(String tokenHash);

    /** 送った結果を書く。送っている間に送り直されていたら（リンクが変わっていたら）書かない。 */
    @Modifying
    @Query("update Invitation i set i.mailStatus = :mailStatus where i.id = :id and i.tokenHash = :tokenHash")
    void setMailStatus(Long id, String tokenHash, MailStatus mailStatus);

    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("delete from Invitation i where i.pendingEmail is null and i.expiresAt < :before")
    int deleteFinished(Instant before);
}
