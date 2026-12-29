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

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import cherry.mastersmith.support.ApiTest;
import cherry.mastersmith.user.User;
import java.util.HashMap;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/** 監査を残す時点（COM-030）。 */
class AuditServiceTest extends ApiTest {

    @Autowired
    AuditService audit;

    @Autowired
    PlatformTransactionManager transactionManager;

    @Test
    void 成功は_確定した後に残す() {
        new TransactionTemplate(transactionManager).executeWithoutResult(status -> {
            audit.success(
                    AuditEntry.of(AuditType.GROUP_CREATED, 1L).target("営業").with("name", "営業"));
            assertThat(audits()).isEmpty();
        });

        assertThat(audits()).containsExactly("GROUP_CREATED:SUCCESS");
        assertThat(auditEvents().getFirst().getDetail()).isEqualTo("{\"name\":\"営業\"}");
    }

    @Test
    void 取り消された処理の_成功は残らず_失敗は残る() {
        TransactionTemplate template = new TransactionTemplate(transactionManager);

        assertThatThrownBy(() -> template.executeWithoutResult(status -> {
                    audit.success(AuditEntry.of(AuditType.GROUP_CREATED, 1L));
                    audit.failure(AuditEntry.of(AuditType.ROLES_IMPORTED, 1L), "VALIDATION_FAILED");
                    throw new IllegalStateException("取り消す");
                }))
                .isInstanceOf(IllegalStateException.class);

        assertThat(audits()).containsExactly("ROLES_IMPORTED:FAILURE:VALIDATION_FAILED");
    }

    @Test
    void 監査を書けなくても_業務は続く() {
        // 自分自身を含むため、JSON にできない
        Map<String, Object> endless = new HashMap<>();
        endless.put("self", endless);
        new TransactionTemplate(transactionManager).executeWithoutResult(status -> {
            audit.success(AuditEntry.of(AuditType.GROUP_CREATED, 1L).with("endless", endless));
            createUser("taro@example.com", false);
        });

        assertThat(audits()).isEmpty();
        assertThat(users.findByEmail("taro@example.com")).isPresent();
    }

    @Test
    void 長すぎるものも_欠けた形で残す() {
        audit.failure(AuditEntry.of(AuditType.ACCESS_DENIED, 1L).target("x\0" + "x".repeat(1000)), "NOT_ADMIN");
        audit.success(AuditEntry.of(AuditType.RECORDS_APPLIED, 1L).with("rows", "x".repeat(1_000_000)));

        assertThat(audits()).containsExactly("ACCESS_DENIED:FAILURE:NOT_ADMIN", "RECORDS_APPLIED:SUCCESS");
        assertThat(auditEvents().getFirst().getTarget())
                .hasSize(1000)
                .startsWith("x x")
                .endsWith("…");
        assertThat(auditEvents().getLast().getDetail()).isNull();
    }

    @Test
    void 名前を変えても_記録に出る名前は起きた時点のまま() {
        User user = createUser("taro@example.com", false);
        audit.success(AuditEntry.of(AuditType.GROUP_CREATED, user.getId()));
        user.setDisplayName("改名した人");
        users.save(user);
        audit.success(AuditEntry.of(AuditType.GROUP_CREATED, user.getId()));

        assertThat(auditEvents())
                .extracting(AuditEvent::getActorName)
                .containsExactly("taro (taro@example.com)", "改名した人 (taro@example.com)");
    }
}
