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
package cherry.mastersmith.dsl;

import java.util.List;
import java.util.Objects;

/**
 * DSL の誤り1つ（DSL-020）。
 *
 * @param line 1 から数えた行。分からなければ null
 * @param path 場所（例 {@code schemas.sales.tables.orders}）。全体の誤りなら null
 * @param messageKey 文言の鍵（{@code i18n/messages*.properties} の {@code dsl.…}）
 * @param arguments 文言に入れる値。DSL に書かれた名前と値の、先頭の 100 文字だけ
 */
record DslError(Kind kind, Integer line, Integer column, String path, String messageKey, List<String> arguments) {

    enum Kind {
        SIZE_LIMIT,
        SYNTAX,
        DEPTH_LIMIT,
        ALIAS_LIMIT,
        FORBIDDEN_TAG,
        DUPLICATE_KEY,
        UNSUPPORTED_VERSION,
        SEMANTIC
    }

    private static final int MAX_ARGUMENT = 100;

    static DslError of(Kind kind, Position position, Path path, String messageKey, String... arguments) {
        return new DslError(
                kind,
                position == null ? null : position.line(),
                position == null ? null : position.column(),
                path == null || path.isRoot() ? null : path.toString(),
                messageKey,
                List.of(arguments));
    }

    /** 利用者が書いた値の、先頭だけ */
    static String excerpt(String value) {
        return value.codePointCount(0, value.length()) <= MAX_ARGUMENT
                ? value
                : value.substring(0, value.offsetByCodePoints(0, MAX_ARGUMENT));
    }

    /** 1 から数えた行と列 */
    record Position(int line, int column) {}

    /** DSL の中の場所。親をたどる形で持ち、大きな DSL でもメモリを使いすぎないようにする */
    static final class Path {

        static final Path ROOT = new Path(null, "");

        private final Path parent;
        private final String name;
        private final int hash;

        private Path(Path parent, String name) {
            this.parent = parent;
            this.name = name;
            this.hash = (parent == null ? 0 : parent.hash) * 31 + name.hashCode();
        }

        Path child(String childName) {
            return new Path(this, childName);
        }

        Path child(int index) {
            return child(Integer.toString(index));
        }

        boolean isRoot() {
            return parent == null;
        }

        @Override
        public boolean equals(Object other) {
            return this == other
                    || other instanceof Path path
                            && hash == path.hash
                            && name.equals(path.name)
                            && Objects.equals(parent, path.parent);
        }

        @Override
        public int hashCode() {
            return hash;
        }

        @Override
        public String toString() {
            return parent == null || parent.isRoot() ? name : parent + "." + name;
        }
    }
}
