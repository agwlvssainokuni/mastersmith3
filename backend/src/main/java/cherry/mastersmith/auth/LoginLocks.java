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
package cherry.mastersmith.auth;

import java.time.Clock;
import java.time.Instant;
import java.util.Collection;
import java.util.Map;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** ログインの失敗の回数とロックを、管理者の画面と再設定のために見る・戻す（USR-020・USR-022）。 */
@Service
public class LoginLocks {

    /** @param lockedUntil 今ロックされていれば、解ける時刻。そうでなければ null */
    public record State(int failureCount, Instant lockedUntil) {}

    private static final State NONE = new State(0, null);

    private final LoginAttemptRepository repository;
    private final Clock clock;

    LoginLocks(LoginAttemptRepository repository, Clock clock) {
        this.repository = repository;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public Map<Long, State> states(Collection<Long> userIds) {
        Instant now = clock.instant();
        Map<Long, State> found = repository.findAllById(userIds).stream()
                .collect(Collectors.toMap(LoginAttempt::getUserId, attempt -> state(attempt, now)));
        return userIds.stream().distinct().collect(Collectors.toMap(id -> id, id -> found.getOrDefault(id, NONE)));
    }

    /** ロックの期限が過ぎていれば、次のログインで数え直しになるため、失敗は無いものとして見せる。 */
    private static State state(LoginAttempt attempt, Instant now) {
        if (attempt.isLocked(now)) {
            return new State(attempt.getFailureCount(), attempt.getLockedUntil());
        }
        return attempt.getLockedUntil() != null ? NONE : new State(attempt.getFailureCount(), null);
    }

    /** @return 戻すものがあったか */
    @Transactional
    public boolean reset(Long userId) {
        return repository
                .lockByUserId(userId)
                .filter(attempt -> !state(attempt, clock.instant()).equals(NONE))
                .map(attempt -> {
                    attempt.reset();
                    return true;
                })
                .orElse(false);
    }
}
