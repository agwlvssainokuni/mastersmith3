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
package cherry.mastersmith.audit;

import cherry.mastersmith.audit.AuditEvent.Result;
import cherry.mastersmith.common.error.ApiException;
import cherry.mastersmith.common.web.TraceIds;
import java.time.Clock;
import java.time.Instant;
import java.util.function.Supplier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.ObjectMapper;

/**
 * 監査の記録（COM-030）。
 *
 * <ul>
 *   <li>成功は、業務の処理が確定した後に残す。取り消されたら残さない。
 *   <li>失敗は、別のトランザクションですぐに残す。業務の処理が取り消されても残る。
 *   <li>書けなくても業務の結果は変えない。
 * </ul>
 */
@Service
public class AuditService {

    static final int MAX_TARGET = 1_000;
    static final int MAX_DETAIL = 1_000_000;

    private static final Logger log = LoggerFactory.getLogger(AuditService.class);

    private final AuditEventRepository repository;
    private final TransactionTemplate newTransaction;
    private final ObjectMapper objectMapper;
    private final ActorNames actors;
    private final TraceIds traceIds;
    private final Clock clock;

    AuditService(
            AuditEventRepository repository,
            PlatformTransactionManager transactionManager,
            ObjectMapper objectMapper,
            ActorNames actors,
            TraceIds traceIds,
            Clock clock) {
        this.repository = repository;
        this.newTransaction = new TransactionTemplate(transactionManager);
        this.newTransaction.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        this.objectMapper = objectMapper;
        this.actors = actors;
        this.traceIds = traceIds;
        this.clock = clock;
    }

    public void success(AuditEntry entry) {
        Instant now = clock.instant();
        if (!TransactionSynchronizationManager.isActualTransactionActive()) {
            save(entry, Result.SUCCESS, null, now);
            return;
        }
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                save(entry, Result.SUCCESS, null, now);
            }
        });
    }

    public void failure(AuditEntry entry, String reason) {
        save(entry, Result.FAILURE, reason, clock.instant());
    }

    /** 業務の処理を行い、断ったときは、その理由を失敗として残す。成功は、処理の中で残す。 */
    public <T> T recordFailure(AuditEntry entry, Supplier<T> work) {
        try {
            return work.get();
        } catch (ApiException e) {
            failure(
                    entry,
                    e.details().get("reason") instanceof String reason
                            ? reason
                            : e.code().name());
            throw e;
        }
    }

    public void recordFailure(AuditEntry entry, Runnable work) {
        recordFailure(entry, () -> {
            work.run();
            return null;
        });
    }

    private void save(AuditEntry entry, Result result, String reason, Instant occurredAt) {
        try {
            String detail = entry.detail().isEmpty() ? null : objectMapper.writeValueAsString(entry.detail());
            if (detail != null && detail.length() > MAX_DETAIL) {
                // 起きたことが残らないより、詳細が欠ける方がよい
                log.error("監査の詳細が長すぎるため、詳細なしで残します: {} {}", entry.type(), result);
                detail = null;
            }
            String kept = detail;
            AuditEntry shortened = entry.target(shorten(entry.target()));
            String traceId = traceIds.current().orElse(null);
            newTransaction.executeWithoutResult(status -> repository.save(new AuditEvent(
                    shortened,
                    result,
                    reason,
                    entry.actorUserId() == null
                            ? null
                            : actors.actorName(entry.actorUserId()).orElse(null),
                    kept,
                    occurredAt,
                    traceId)));
        } catch (RuntimeException e) {
            log.error("監査を書けませんでした: {} {}", entry.type(), result, e);
        }
    }

    /** 要求の URL や入力した文字を対象にすることがあるため、長さと、DB が受け付けない文字を直す。 */
    private static String shorten(String target) {
        if (target == null) {
            return null;
        }
        String safe = target.replace('\0', ' ');
        return safe.length() <= MAX_TARGET ? safe : safe.substring(0, MAX_TARGET - 1) + "…";
    }
}
