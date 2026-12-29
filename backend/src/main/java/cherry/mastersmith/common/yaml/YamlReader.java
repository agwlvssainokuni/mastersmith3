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
package cherry.mastersmith.common.yaml;

import cherry.mastersmith.common.error.ApiException;
import cherry.mastersmith.common.error.ErrorCode;
import cherry.mastersmith.common.error.FieldError;
import java.io.StringReader;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.yaml.snakeyaml.LoaderOptions;
import org.yaml.snakeyaml.Yaml;
import org.yaml.snakeyaml.error.Mark;
import org.yaml.snakeyaml.error.MarkedYAMLException;
import org.yaml.snakeyaml.error.YAMLException;
import org.yaml.snakeyaml.events.AliasEvent;
import org.yaml.snakeyaml.events.CollectionStartEvent;
import org.yaml.snakeyaml.events.Event;
import org.yaml.snakeyaml.events.ScalarEvent;
import org.yaml.snakeyaml.nodes.MappingNode;
import org.yaml.snakeyaml.nodes.Node;
import org.yaml.snakeyaml.nodes.NodeTuple;
import org.yaml.snakeyaml.nodes.ScalarNode;
import org.yaml.snakeyaml.nodes.SequenceNode;
import org.yaml.snakeyaml.nodes.Tag;

/**
 * 利用者が渡した YAML を読む（ROL-040）。
 *
 * <p>Java のオブジェクトには変換せず、項目を1つずつ取り出す。誤りは途中で止めずに集め、場所（例 {@code users[0].email}）と行を付ける。
 */
public final class YamlReader {

    /** @param line 1 から数えた行。分からなければ null */
    public record Problem(String location, Integer line, String reason) {}

    private static final int MAX_BYTES = 5 * 1024 * 1024;

    /** どの名前の項目も受け付ける */
    private static final String[] ANY = {};

    private final List<Problem> problems = new ArrayList<>();

    /** @return いちばん外側の対応。読めなければ null（誤りは集めてある） */
    public Entry read(byte[] content, String... allowed) {
        Node node;
        try {
            String text = StandardCharsets.UTF_8
                    .newDecoder()
                    .decode(ByteBuffer.wrap(content))
                    .toString();
            if (content.length > MAX_BYTES) {
                throw new ApiException(ErrorCode.PAYLOAD_TOO_LARGE);
            }
            LoaderOptions options = new LoaderOptions();
            options.setCodePointLimit(MAX_BYTES);
            options.setMaxAliasesForCollections(0);
            String yaml = text.startsWith("\uFEFF") ? text.substring(1) : text;
            for (Event event : new Yaml(options).parse(new StringReader(yaml))) {
                if (event instanceof AliasEvent || hasTag(event)) {
                    // 書いた人の意図と違う値になりやすく、別名は大きくふくらませることもできる
                    problems.add(new Problem("", event.getStartMark().getLine() + 1, FieldError.NOT_ALLOWED));
                    return null;
                }
            }
            node = new Yaml(options).compose(new StringReader(yaml));
        } catch (CharacterCodingException e) {
            problems.add(new Problem("", null, FieldError.INVALID_CHARACTER));
            return null;
        } catch (YAMLException e) {
            Mark mark = e instanceof MarkedYAMLException marked ? marked.getProblemMark() : null;
            problems.add(new Problem("", mark == null ? null : mark.getLine() + 1, FieldError.MALFORMED));
            return null;
        }
        if (node instanceof MappingNode mapping) {
            return new Entry("", mapping, allowed);
        }
        problems.add(new Problem("", null, node == null ? FieldError.REQUIRED : FieldError.INVALID_VALUE));
        return null;
    }

    private static boolean hasTag(Event event) {
        return switch (event) {
            case ScalarEvent scalar -> scalar.getTag() != null;
            case CollectionStartEvent collection -> collection.getTag() != null;
            default -> false;
        };
    }

    /** 集めた誤りがあれば、行の順に並べて、まとめて 400 にする。 */
    public void throwIfInvalid() {
        if (!problems.isEmpty()) {
            problems.sort(Comparator.comparing(Problem::line, Comparator.nullsFirst(Comparator.naturalOrder())));
            throw new ApiException(
                    ErrorCode.VALIDATION_FAILED, List.of(), Map.of("errors", List.copyOf(problems)), null);
        }
    }

    private static int lineOf(Node node) {
        return node.getStartMark().getLine() + 1;
    }

    /** 名前と値の対応1つ */
    public final class Entry {

        private final String path;
        private final Node node;
        private final Map<String, Node> values = new LinkedHashMap<>();

        private Entry(String path, MappingNode node, String... allowed) {
            this.path = path;
            this.node = node;
            Set<String> names = allowed == ANY ? null : Set.of(allowed);
            for (NodeTuple tuple : node.getValue()) {
                String name = tuple.getKeyNode() instanceof ScalarNode scalar ? scalar.getValue() : "?";
                if (names == null ? !(tuple.getKeyNode() instanceof ScalarNode) : !names.contains(name)) {
                    problems.add(new Problem(child(name), lineOf(tuple.getKeyNode()), FieldError.UNKNOWN_FIELD));
                } else if (values.putIfAbsent(name, tuple.getValueNode()) != null) {
                    problems.add(new Problem(child(name), lineOf(tuple.getKeyNode()), FieldError.DUPLICATE));
                }
            }
        }

        private String child(String name) {
            return path.isEmpty() ? name : path + "." + name;
        }

        public String path() {
            return path;
        }

        public int line() {
            return lineOf(node);
        }

        /** 1つの項目の行。書いていなければ、この対応の行 */
        public int line(String name) {
            Node value = values.get(name);
            return value == null ? line() : lineOf(value);
        }

        /** この対応の全体についての誤り */
        public void problem(String reason) {
            problems.add(new Problem(path, line(), reason));
        }

        /** 1つの項目についての誤り */
        public void problem(String name, String reason) {
            problems.add(new Problem(child(name), line(name), reason));
        }

        /** 書いてある項目の名前（書いた順） */
        public Set<String> names() {
            return Collections.unmodifiableSet(values.keySet());
        }

        public boolean has(String name) {
            return values.containsKey(name);
        }

        /** 文字の値。書いていなければ null。形が違えば誤りにして null を返す。 */
        public String text(String name) {
            Node value = values.get(name);
            if (value == null) {
                return null;
            }
            if (!(value instanceof ScalarNode scalar)) {
                problem(name, FieldError.INVALID_VALUE);
                return null;
            }
            if (Tag.NULL.equals(scalar.getTag()) || scalar.getValue().isEmpty()) {
                problem(name, FieldError.REQUIRED);
                return null;
            }
            return scalar.getValue();
        }

        public String requiredText(String name) {
            if (!has(name)) {
                problem(name, FieldError.REQUIRED);
                return null;
            }
            return text(name);
        }

        /** 決まった値のどれか。書いていなければ null */
        public String choice(String name, Collection<String> choices) {
            String value = text(name);
            if (value != null && !choices.contains(value)) {
                problem(name, FieldError.INVALID_VALUE);
                return null;
            }
            return value;
        }

        public Boolean bool(String name) {
            String value = choice(name, List.of("true", "false"));
            return value == null ? null : Boolean.valueOf(value);
        }

        /** 整数。書いていなければ null */
        public Integer integer(String name) {
            String value = text(name);
            if (value == null) {
                return null;
            }
            if (!value.matches("-?[0-9]{1,9}")) {
                problem(name, FieldError.INVALID_VALUE);
                return null;
            }
            return Integer.valueOf(value);
        }

        /** 書いてある値が、名前と値の対応か */
        public boolean isEntry(String name) {
            return values.get(name) instanceof MappingNode;
        }

        /** 中に入れた対応1つ。書いていなければ null */
        public Entry entry(String name, String... allowed) {
            Node value = values.get(name);
            if (value == null) {
                return null;
            }
            if (value instanceof MappingNode mapping) {
                return new Entry(child(name), mapping, allowed);
            }
            problem(name, FieldError.INVALID_VALUE);
            return null;
        }

        /** 中に入れた、好きな名前を項目にできる対応。書いていなければ null */
        public Entry openEntry(String name) {
            return entry(name, ANY);
        }

        /** 文字の並び。書いていなければ空 */
        public List<String> texts(String name) {
            Node value = values.get(name);
            if (value == null) {
                return List.of();
            }
            if (value instanceof SequenceNode sequence
                    && sequence.getValue().stream()
                            .allMatch(item -> item instanceof ScalarNode scalar
                                    && !Tag.NULL.equals(scalar.getTag())
                                    && !scalar.getValue().isEmpty())) {
                return sequence.getValue().stream()
                        .map(item -> ((ScalarNode) item).getValue())
                        .toList();
            }
            problem(name, FieldError.INVALID_VALUE);
            return List.of();
        }

        /** 対応の並び。書いていなければ空 */
        public List<Entry> entries(String name, String... allowed) {
            Node value = values.get(name);
            if (value == null) {
                return List.of();
            }
            if (!(value instanceof SequenceNode sequence)) {
                problem(name, FieldError.INVALID_VALUE);
                return List.of();
            }
            List<Entry> result = new ArrayList<>();
            for (int i = 0; i < sequence.getValue().size(); i++) {
                Node item = sequence.getValue().get(i);
                String itemPath = child(name) + "[" + i + "]";
                if (item instanceof MappingNode mapping) {
                    result.add(new Entry(itemPath, mapping, allowed));
                } else {
                    problems.add(new Problem(itemPath, lineOf(item), FieldError.INVALID_VALUE));
                }
            }
            return result;
        }
    }
}
