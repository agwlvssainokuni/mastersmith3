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

import java.time.Clock;
import java.time.Duration;
import java.util.concurrent.TimeUnit;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/** 終わった招待（完了・取り消し・置き換え）を消す（USR-010）。招待中のものは、期限が切れていても残す。 */
@Component
class InvitationCleanup {

    private static final Logger log = LoggerFactory.getLogger(InvitationCleanup.class);

    /** 期限が切れてから残しておく長さ */
    private static final Duration RETENTION = Duration.ofDays(90);

    private final InvitationRepository invitations;
    private final Clock clock;

    InvitationCleanup(InvitationRepository invitations, Clock clock) {
        this.invitations = invitations;
        this.clock = clock;
    }

    @Scheduled(initialDelay = 10, fixedDelay = 24 * 60, timeUnit = TimeUnit.MINUTES)
    @Transactional
    public void run() {
        log.info(
                "終わった招待を消しました: {} 件", invitations.deleteFinished(clock.instant().minus(RETENTION)));
    }
}
