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

/** 列の型の分類（REC-004）。絞り込み・入力・検証・値の変換は、すべてこの分類で決める。 */
public enum ValueType {
    STRING(true),
    INTEGER(true),
    DECIMAL(true),
    BOOLEAN(true),
    DATE(true),
    TIME(true),
    DATETIME(true),
    DATETIME_TZ(true),
    /** 時差つきの時刻（PostgreSQL だけ）。UTC に直さず、入っている時差のまま扱う */
    TIME_TZ(true),
    UUID(true),
    /** 値を読まない */
    BINARY(false),
    /** 文字にして表示するだけ */
    OTHER(false);

    private final boolean editable;

    ValueType(boolean editable) {
        this.editable = editable;
    }

    public boolean isEditable() {
        return editable;
    }
}
