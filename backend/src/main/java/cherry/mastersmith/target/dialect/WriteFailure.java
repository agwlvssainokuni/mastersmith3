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
package cherry.mastersmith.target.dialect;

/** 対象DB が書き込みを断った理由（REC-023）。 */
public enum WriteFailure {
    DUPLICATE,
    REFERENCE_NOT_FOUND,
    REFERENCED,
    NOT_NULL,
    /** 長さ・桁・CHECK 制約など */
    VALUE_REJECTED,
    /** 対象DB の利用者に、書き込みの権限が無い */
    DENIED_BY_DATABASE
}
