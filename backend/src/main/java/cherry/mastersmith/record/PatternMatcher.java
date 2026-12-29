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

import cherry.mastersmith.common.error.FieldError;
import java.time.Duration;
import java.util.HashMap;
import java.util.Map;
import java.util.regex.Pattern;

/** DSL の正規表現を、時間を区切って照合する（REC-022）。1回の要求で1つを使い回す。 */
final class PatternMatcher {

    private static final long EACH = Duration.ofMillis(100).toNanos();
    private static final long TOTAL = Duration.ofSeconds(1).toNanos();

    /** 時間切れを、照合の途中から抜けて知らせる */
    private static final class TimeUp extends RuntimeException {
        TimeUp() {
            super(null, null, false, false);
        }
    }

    /** 1文字読むたびに時計を見る文字列。正規表現の照合は、外から止められないため */
    private record Timed(CharSequence text, long end) implements CharSequence {

        @Override
        public char charAt(int index) {
            if (System.nanoTime() - end > 0) {
                throw new TimeUp();
            }
            return text.charAt(index);
        }

        @Override
        public int length() {
            return text.length();
        }

        @Override
        public CharSequence subSequence(int start, int stop) {
            return new Timed(text.subSequence(start, stop), end);
        }

        @Override
        public String toString() {
            return text.toString();
        }
    }

    private final Map<String, Pattern> patterns = new HashMap<>();
    private long used;

    /** @return 値の全体が合わないか、時間切れなら、その理由。合えば null */
    String check(String regex, String text) {
        long start = System.nanoTime();
        try {
            return patterns.computeIfAbsent(regex, Pattern::compile)
                            .matcher(new Timed(text, start + Math.min(EACH, TOTAL - used)))
                            .matches()
                    ? null
                    : FieldError.PATTERN_MISMATCH;
        } catch (TimeUp | StackOverflowError _) {
            return FieldError.PATTERN_TIMEOUT;
        } finally {
            used += System.nanoTime() - start;
        }
    }
}
