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

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Duration;
import java.time.Instant;

/** ログインの連続の失敗とロック（AUT-002）。 */
@Entity
@Table(name = "login_attempts")
class LoginAttempt {

    @Id
    private Long userId;

    @Column(nullable = false)
    private int failureCount;

    private Instant lockedUntil;

    protected LoginAttempt() {}

    LoginAttempt(Long userId) {
        this.userId = userId;
    }

    boolean isLocked(Instant now) {
        return lockedUntil != null && now.isBefore(lockedUntil);
    }

    /** ロックの期限が過ぎていれば、数え直しにする。 */
    void unlockIfExpired(Instant now) {
        if (lockedUntil != null && !now.isBefore(lockedUntil)) {
            reset();
        }
    }

    /** @return この失敗でロックしたか */
    boolean fail(Instant now, int threshold, Duration duration) {
        failureCount++;
        if (failureCount < threshold) {
            return false;
        }
        lockedUntil = now.plus(duration);
        return true;
    }

    void reset() {
        failureCount = 0;
        lockedUntil = null;
    }

    Long getUserId() {
        return userId;
    }

    int getFailureCount() {
        return failureCount;
    }

    Instant getLockedUntil() {
        return lockedUntil;
    }
}
