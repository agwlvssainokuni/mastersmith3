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

import java.util.LinkedHashMap;
import java.util.Map;

/** 監査に残す内容。パスワード・トークン・行の値を入れてはいけない。 */
public record AuditEntry(AuditType type, Long actorUserId, String target, Map<String, Object> detail) {

    public static AuditEntry of(AuditType type, Long actorUserId) {
        return new AuditEntry(type, actorUserId, null, Map.of());
    }

    public AuditEntry target(String value) {
        return new AuditEntry(type, actorUserId, value, detail);
    }

    /** 詳細の項目を足す。値が null の項目は残さない。 */
    public AuditEntry with(String key, Object value) {
        if (value == null) {
            return this;
        }
        Map<String, Object> next = new LinkedHashMap<>(detail);
        next.put(key, value);
        return new AuditEntry(type, actorUserId, target, next);
    }
}
