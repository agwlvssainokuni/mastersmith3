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

import java.util.Map;
import java.util.function.Function;

/** ロール1つの設定と、そこから決まる実効権限（ROL-011）。 */
record Settings(Map<Scope, Setting> values) {

    static final Settings NONE = new Settings(Map.of());

    /** @param source 値を決めた設定の対象。どこにも設定が無ければ null */
    record Effective<T>(T value, Scope source) {}

    Setting of(Scope scope) {
        return values.getOrDefault(scope, Setting.UNSET);
    }

    Effective<MainLevel> main(Scope scope) {
        return find(scope, Setting::main, MainLevel.NONE);
    }

    Effective<Boolean> create(Scope scope) {
        return find(scope, Setting::create, false);
    }

    Effective<Boolean> delete(Scope scope) {
        return find(scope, Setting::delete, false);
    }

    /** 対象から上の階層へ順に見て、最初に見つかった値を使う。 */
    private <T> Effective<T> find(Scope scope, Function<Setting, T> item, T otherwise) {
        for (Scope candidate : scope.chain()) {
            T value = item.apply(of(candidate));
            if (value != null) {
                return new Effective<>(value, candidate);
            }
        }
        return new Effective<>(otherwise, null);
    }
}
