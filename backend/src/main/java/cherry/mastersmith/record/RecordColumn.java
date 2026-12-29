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

import cherry.mastersmith.dsl.DslModel;
import cherry.mastersmith.dsl.DslModel.OptionSource;
import cherry.mastersmith.dsl.DslModel.Validation;
import cherry.mastersmith.dsl.DslModel.ValidationType;
import cherry.mastersmith.role.ColumnAccess;
import cherry.mastersmith.role.Denial;
import cherry.mastersmith.target.ValueType;
import cherry.mastersmith.target.value.ColumnType;
import java.math.BigDecimal;
import java.util.List;

/**
 * 読める列1つ。
 *
 * @param reference 値を選べる参照先。選ばない列か、参照先を読めなければ null
 * @param update すでにある行の、この列を変えられない理由
 * @param create 作る行の、この列に値を入れられない理由
 */
record RecordColumn(ColumnAccess access, Reference reference, Denial update, Denial create) {

    String name() {
        return access.name();
    }

    ColumnType type() {
        return access.type();
    }

    ValueType valueType() {
        return access.type().valueType();
    }

    DslModel.Column definition() {
        return access.definition();
    }

    boolean primaryKey() {
        return access.primaryKey();
    }

    /** 値を読んでよい列か */
    boolean readable() {
        return !access.secret();
    }

    /** 一覧か詳細に出す列か。主キーは、行を見分けるためにいつも出す */
    boolean shown() {
        return definition().list().visible() || definition().detail().visible() || primaryKey();
    }

    /** CSV に入れる列か（REC-040） */
    boolean exported() {
        return shown() && readable() && valueType() != ValueType.BINARY;
    }

    boolean required() {
        return definition().validation(ValidationType.REQUIRED).isPresent();
    }

    boolean nullable() {
        return definition().dbType().nullable();
    }

    boolean unique() {
        return definition().validation(ValidationType.UNIQUE).isPresent();
    }

    /** 文字数の上限。DSL の {@code maxLength} と、型の長さの小さい方。無ければ null */
    Integer maxLength() {
        BigDecimal written = number(ValidationType.MAX_LENGTH);
        Integer declared = type().maxLength();
        if (valueType() != ValueType.STRING || written == null) {
            return declared;
        }
        int limit = written.min(BigDecimal.valueOf(Integer.MAX_VALUE)).intValue();
        return declared == null ? limit : Integer.valueOf(Math.min(limit, declared));
    }

    /** 数を持つ検証の値。無ければ null */
    BigDecimal number(ValidationType type) {
        return definition().validation(type).map(Validation::number).orElse(null);
    }

    /** 固定の選択肢。無ければ空 */
    List<DslModel.OptionItem> choices() {
        DslModel.Options options = definition().options();
        return options != null && options.source() == OptionSource.FIXED ? options.items() : List.of();
    }
}
