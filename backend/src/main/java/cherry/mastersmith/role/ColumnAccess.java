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

import cherry.mastersmith.dsl.DslModel;
import cherry.mastersmith.target.value.ColumnType;

/**
 * 読める列1つと、できること（ROL-012）。
 *
 * @param update すでにある行の、この列を変えられない理由。変えられるなら null
 * @param create 作る行の、この列に値を入れられない理由。入れられるなら null
 */
public record ColumnAccess(
        String name, DslModel.Column definition, ColumnType type, boolean primaryKey, Denial update, Denial create) {

    /** 値を画面に出さない列か。対象DB からも値を読まない（REC-002） */
    public boolean secret() {
        return definition.formPart() == DslModel.FormPart.PASSWORD;
    }
}
