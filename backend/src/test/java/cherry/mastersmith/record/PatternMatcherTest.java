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

import java.time.Duration;
import org.junit.jupiter.api.Test;

class PatternMatcherTest {

    @Test
    void 値の全体に当てる() {
        PatternMatcher matcher = new PatternMatcher();
        assertThat(matcher.check("[A-Z]+", "ABC")).isNull();
        assertThat(matcher.check("[A-Z]+", "ABC1")).isEqualTo("PATTERN_MISMATCH");
        assertThat(matcher.check("^[A-Z]+$", "ABC\n")).isEqualTo("PATTERN_MISMATCH");
    }

    @Test
    void 終わらない照合は_値ごとと_全体の時間で打ち切る() {
        PatternMatcher matcher = new PatternMatcher();
        // 後ろへの参照があると、Java は途中の結果を覚えずに、すべての分け方を試す
        String slow = "(x*)(x*)(x*)(x*)(x*)(x*)\\1\\2\\3\\4y";
        String text = "x".repeat(2_000);
        long start = System.nanoTime();
        for (int i = 0; i < 100; i++) {
            assertThat(matcher.check(slow, text)).isEqualTo("PATTERN_TIMEOUT");
        }
        assertThat(Duration.ofNanos(System.nanoTime() - start)).isLessThan(Duration.ofSeconds(5));
        // 時間を使い切った後は、短い照合もしない
        assertThat(matcher.check("a", "a")).isEqualTo("PATTERN_TIMEOUT");
    }
}
