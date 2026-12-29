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
package cherry.mastersmith.mail;

import java.time.Duration;

/** 期限の長さの書き方。受け取る人のタイムゾーンは分からないため、時刻でなく長さで書く。 */
public final class Durations {

    private Durations() {}

    public static String format(Duration duration, String language) {
        boolean hours = duration.toMinutes() % 60 == 0;
        long value = hours ? duration.toHours() : Math.max(1, duration.toMinutes());
        if (language.equals("ja")) {
            return value + (hours ? " 時間" : " 分");
        }
        return value + (hours ? " hour" : " minute") + (value == 1 ? "" : "s");
    }
}
