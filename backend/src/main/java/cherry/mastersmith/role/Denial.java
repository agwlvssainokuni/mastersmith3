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
package cherry.mastersmith.role;

/** できない理由（ROL-012）。 */
public enum Denial {
    VIEW,
    WRITE_NOT_CONFIGURED,
    NO_PRIMARY_KEY,
    PRIMARY_KEY_NOT_READABLE,
    PRIMARY_KEY_NOT_COMPARABLE,
    /** すでにある行の主キーは変えられない */
    PRIMARY_KEY,
    NO_PERMISSION,
    HIDDEN_BY_DSL,
    UNSUPPORTED_TYPE,
    /** 参照先のテーブルか、値・見出しの列を読めない（REC-030） */
    REFERENCE_NOT_READABLE
}
