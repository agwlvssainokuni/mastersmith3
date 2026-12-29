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

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;

/** 監査の記録の1行（COM-031）。書いた後は変えない。 */
@Entity
@Table(name = "audit_events")
public class AuditEvent {

    public enum Result {
        SUCCESS,
        FAILURE
    }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, updatable = false)
    private Instant occurredAt;

    @Enumerated(EnumType.STRING)
    @Column(name = "event_type", nullable = false, updatable = false, length = 50)
    private AuditType type;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, updatable = false, length = 10)
    private Result result;

    @Column(updatable = false, length = 50)
    private String reason;

    @Column(updatable = false)
    private Long actorUserId;

    @Column(updatable = false, length = 400)
    private String actorName;

    @Column(updatable = false, length = AuditService.MAX_TARGET)
    private String target;

    @Column(updatable = false, length = AuditService.MAX_DETAIL)
    private String detail;

    @Column(updatable = false, length = 64)
    private String traceId;

    protected AuditEvent() {}

    AuditEvent(
            AuditEntry entry,
            Result result,
            String reason,
            String actorName,
            String detail,
            Instant occurredAt,
            String traceId) {
        this.type = entry.type();
        this.result = result;
        this.reason = reason;
        this.actorUserId = entry.actorUserId();
        this.actorName = actorName;
        this.target = entry.target();
        this.detail = detail;
        this.occurredAt = occurredAt;
        this.traceId = traceId;
    }

    public Long getId() {
        return id;
    }

    public Instant getOccurredAt() {
        return occurredAt;
    }

    public AuditType getType() {
        return type;
    }

    public Result getResult() {
        return result;
    }

    public String getReason() {
        return reason;
    }

    public Long getActorUserId() {
        return actorUserId;
    }

    /** 起きた時点の、操作した人の名前 */
    public String getActorName() {
        return actorName;
    }

    public String getTarget() {
        return target;
    }

    public String getDetail() {
        return detail;
    }

    public String getTraceId() {
        return traceId;
    }
}
