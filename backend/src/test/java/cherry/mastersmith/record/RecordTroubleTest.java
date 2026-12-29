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
package cherry.mastersmith.record;

import static org.assertj.core.api.Assertions.assertThat;

import cherry.mastersmith.audit.AuditEvent;
import cherry.mastersmith.support.TargetServer;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

/** 対象DB の時間切れと、途中で切れた通信（COM-004・REC-023）。大量に読んだことの記録（COM-032）。 */
@TestPropertySource(properties = {"ms.target.statement-timeout=1s", "ms.audit.bulk-access-threshold=50"})
abstract class RecordTroubleTest extends RecordTest {

    private AuditEvent lastAudit() {
        return auditEvents().getLast();
    }

    @Test
    void ほかの処理が行を押さえていたら_時間で打ち切り_何も変えない() {
        useDsl();
        grantAll();
        Map<String, Object> update = change("UPDATE", "orders", Map.of("id", "1"), Map.of("order", "77"));

        MvcTestResult[] result = new MvcTestResult[1];
        target.whileLocked(
                "SELECT * FROM \"sales\".\"orders\" WHERE \"id\" = 1 FOR UPDATE",
                () -> result[0] = apply("orders", List.of(update)));

        assertThat(result[0]).as(body(result[0])).hasStatus(504);
        assertThat(value(result[0], "$.code")).isEqualTo("TARGET_DB_TIMEOUT");
        assertThat(audits()).endsWith("RECORDS_APPLIED:FAILURE:TARGET_DB_TIMEOUT");
        assertThat(value(getRow("orders", Map.of("id", "1")), "$.values.order")).isEqualTo("3");
        // 接続は使い続けられる
        assertThat(apply("orders", List.of(change("UPDATE", "orders", Map.of("id", "1"), Map.of("order", "4")))))
                .hasStatusOk();
        assertThat(apply("orders", List.of(change("UPDATE", "orders", Map.of("id", "1"), Map.of("order", "3")))))
                .hasStatusOk();
    }

    @Test
    void 終わらない問い合わせは_時間で打ち切る() {
        createTables(List.of("e_dummy"), "CREATE TABLE \"sales\".\"e_dummy\" (\"id\" INT NOT NULL PRIMARY KEY)");
        target.execute("CREATE VIEW \"sales\".\"e_slow\" AS SELECT COUNT(*) AS \"n\" FROM information_schema.columns a"
                + " CROSS JOIN information_schema.columns b CROSS JOIN information_schema.columns c");
        try {
            target.execute("GRANT SELECT ON \"sales\".\"e_slow\" TO reader");
            useDsl();
            grantAll();

            MvcTestResult result = search("e_slow", Map.of());

            assertThat(result).as(body(result)).hasStatus(504);
            assertThat(value(result, "$.code")).isEqualTo("TARGET_DB_TIMEOUT");
            assertThat(search("orders", Map.of())).hasStatusOk();
        } finally {
            target.execute("DROP VIEW \"sales\".\"e_slow\"");
        }
    }

    @Test
    void 多くの行を1回で読んだら_監査に残す() {
        createTables(
                List.of("e_bulk"),
                "CREATE TABLE \"sales\".\"e_bulk\" (\"id\" INT NOT NULL PRIMARY KEY)",
                "INSERT INTO \"sales\".\"e_bulk\" VALUES "
                        + IntStream.rangeClosed(1, 50)
                                .mapToObj(i -> "(" + i + ")")
                                .collect(Collectors.joining(", ")));
        useDsl();
        grantAll();

        assertThat(search("e_bulk", Map.of("size", 20))).hasStatusOk();
        assertThat(audits()).doesNotContain("BULK_DATA_READ:SUCCESS");

        assertThat(search("e_bulk", Map.of("size", 50))).hasStatusOk();
        assertThat(audits()).endsWith("BULK_DATA_READ:SUCCESS");
        assertThat(lastAudit().getTarget()).isEqualTo("sales.e_bulk");
        assertThat(lastAudit().getDetail()).contains("\"rows\":50");
    }

    @Tag("container")
    @ContextConfiguration(initializers = TargetServer.UsePostgreSql.class)
    static class PostgreSqlTest extends RecordTroubleTest {

        /** 確定するときに、対象DB の側から接続を切る。 */
        @Test
        void 確定の途中で切れたら_保存できたか分からないと伝える() {
            createTables(
                    List.of("e_cut"),
                    "CREATE TABLE \"sales\".\"e_cut\" (\"id\" INT NOT NULL PRIMARY KEY)",
                    "CREATE FUNCTION \"sales\".\"cut\"() RETURNS trigger LANGUAGE plpgsql AS"
                            + " $$ BEGIN PERFORM pg_terminate_backend(pg_backend_pid()); RETURN NULL; END $$",
                    "CREATE CONSTRAINT TRIGGER \"cut\" AFTER INSERT ON \"sales\".\"e_cut\""
                            + " DEFERRABLE INITIALLY DEFERRED FOR EACH ROW EXECUTE FUNCTION \"sales\".\"cut\"()");
            try {
                useDsl();
                grantAll();

                MvcTestResult result = apply("e_cut", List.of(create(Map.of("id", "9"))));

                assertThat(result).as(body(result)).hasStatus(503);
                assertThat(value(result, "$.code")).isEqualTo("RESULT_UNKNOWN");
                // 後で確かめられるように、どの行かも残す
                assertThat(audits()).endsWith("RECORDS_APPLIED:FAILURE:RESULT_UNKNOWN");
                AuditEvent last = auditEvents().getLast();
                assertThat(last.getDetail()).contains("CREATE", "\"9\"");
                // 切れた接続は捨て、次は新しくつなぐ
                assertThat(apply(
                                "orders", List.of(change("UPDATE", "orders", Map.of("id", "1"), Map.of("order", "3")))))
                        .hasStatusOk();
            } finally {
                target.execute("DROP TABLE \"sales\".\"e_cut\"", "DROP FUNCTION \"sales\".\"cut\"()");
            }
        }
    }

    @Tag("container")
    @ContextConfiguration(initializers = TargetServer.UseMySql.class)
    static class MySqlTest extends RecordTroubleTest {}

    @Tag("container")
    @ContextConfiguration(initializers = TargetServer.UseMariaDb.class)
    static class MariaDbTest extends RecordTroubleTest {}
}
