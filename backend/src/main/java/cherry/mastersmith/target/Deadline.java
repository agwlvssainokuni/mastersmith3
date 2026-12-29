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
package cherry.mastersmith.target;

import java.sql.SQLException;
import java.sql.SQLTimeoutException;
import java.time.Duration;

/**
 * 文1つにかけてよい時間（PLT-011 の {@code MS_TARGET_STATEMENT_TIMEOUT}）。
 *
 * <p>ドライバーの時計は、結果が返り始めるまでしか動かないことがある。行を少しずつ受け取るときは、受け取る側でも確かめる。
 */
public final class Deadline {

    private final long end;

    private Deadline(long end) {
        this.end = end;
    }

    public static Deadline after(Duration limit) {
        return new Deadline(System.nanoTime() + limit.toNanos());
    }

    /** 行を1つ受け取るたびに呼ぶ。 */
    public void check() throws SQLException {
        if (System.nanoTime() - end > 0) {
            throw new SQLTimeoutException("deadline");
        }
    }
}
