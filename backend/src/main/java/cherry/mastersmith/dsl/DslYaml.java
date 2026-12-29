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

import cherry.mastersmith.dsl.DslError.Kind;
import cherry.mastersmith.dsl.DslError.Path;
import cherry.mastersmith.dsl.DslError.Position;
import java.io.StringReader;
import java.math.BigDecimal;
import java.math.BigInteger;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import org.yaml.snakeyaml.LoaderOptions;
import org.yaml.snakeyaml.composer.Composer;
import org.yaml.snakeyaml.error.Mark;
import org.yaml.snakeyaml.error.MarkedYAMLException;
import org.yaml.snakeyaml.error.YAMLException;
import org.yaml.snakeyaml.events.AliasEvent;
import org.yaml.snakeyaml.events.CollectionEndEvent;
import org.yaml.snakeyaml.events.CollectionStartEvent;
import org.yaml.snakeyaml.events.Event;
import org.yaml.snakeyaml.events.ScalarEvent;
import org.yaml.snakeyaml.nodes.MappingNode;
import org.yaml.snakeyaml.nodes.Node;
import org.yaml.snakeyaml.nodes.NodeTuple;
import org.yaml.snakeyaml.nodes.ScalarNode;
import org.yaml.snakeyaml.nodes.SequenceNode;
import org.yaml.snakeyaml.nodes.Tag;
import org.yaml.snakeyaml.parser.Parser;
import org.yaml.snakeyaml.parser.ParserImpl;
import org.yaml.snakeyaml.reader.StreamReader;
import org.yaml.snakeyaml.resolver.Resolver;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.JsonNodeFactory;
import tools.jackson.databind.node.ObjectNode;

/**
 * DSL を、信頼できない YAML として読む（DSL-010 の 1〜3 段目）。
 *
 * <p>Java のオブジェクトは作らず、JSON の形と、場所ごとの行・列だけを作る。見つけた最初の誤りで止める。
 */
final class DslYaml {

    static final int MAX_LINE = 65_536;
    static final int MAX_DEPTH = 50;
    static final int MAX_ALIASES = 100;
    static final int MAX_NODES = 1_000_000;

    /** 読めたもの。positions は、対応の項目では名前の、並びの要素ではその要素の場所 */
    record Document(JsonNode json, Map<Path, Position> positions) {

        Position position(Path path) {
            return positions.get(path);
        }
    }

    static final class Rejected extends Exception {

        private final transient DslError error;

        private Rejected(DslError error) {
            super(error.messageKey());
            this.error = error;
        }

        DslError error() {
            return error;
        }
    }

    /** SnakeYAML の処理の途中で止めるための例外 */
    private static final class Stop extends RuntimeException {

        private final transient DslError error;

        private Stop(DslError error) {
            super(error.messageKey(), null, false, false);
            this.error = error;
        }
    }

    private DslYaml() {}

    static Document read(byte[] content, long maxBytes) throws Rejected {
        if (content.length > maxBytes) {
            throw new Rejected(DslError.of(Kind.SIZE_LIMIT, null, null, "dsl.limit.size", Long.toString(maxBytes)));
        }
        try {
            String text = decode(content);
            checkLines(text);
            LoaderOptions options = new LoaderOptions();
            // 同じ決まりを、位置を付けて先に確かめている。ここは二重の守り
            options.setNestingDepthLimit(MAX_DEPTH);
            options.setMaxAliasesForCollections(MAX_ALIASES);
            options.setCodePointLimit(Integer.MAX_VALUE);
            options.setAllowDuplicateKeys(false);
            options.setAllowRecursiveKeys(false);
            options.setProcessComments(false);
            options.setMergeOnCompose(false);
            options.setTagInspector(_ -> false);
            LimitingParser parser =
                    new LimitingParser(new ParserImpl(new StreamReader(new StringReader(text)), options));
            Node root = new Composer(parser, new Resolver(), options).getSingleNode();
            return new Converter(parser.aliasPositions).convert(root);
        } catch (Stop e) {
            throw new Rejected(e.error);
        } catch (MarkedYAMLException e) {
            Mark mark = e.getProblemMark() == null ? e.getContextMark() : e.getProblemMark();
            throw new Rejected(
                    DslError.of(Kind.SYNTAX, mark == null ? null : positionOf(mark), null, "dsl.yaml.malformed"));
        } catch (YAMLException e) {
            throw new Rejected(DslError.of(Kind.SYNTAX, null, null, "dsl.yaml.malformed"));
        }
    }

    private static Position positionOf(Mark mark) {
        return new Position(mark.getLine() + 1, mark.getColumn() + 1);
    }

    private static Position positionOf(Node node) {
        return positionOf(node.getStartMark());
    }

    private static String decode(byte[] content) {
        try {
            String text = StandardCharsets.UTF_8
                    .newDecoder()
                    .decode(ByteBuffer.wrap(content))
                    .toString();
            return text.startsWith("\uFEFF") ? text.substring(1) : text;
        } catch (CharacterCodingException e) {
            throw new Stop(DslError.of(Kind.SYNTAX, null, null, "dsl.yaml.encoding"));
        }
    }

    /** 長すぎる行は、読む部品の中で大きな文字列を何度も作るため、先に止める。 */
    private static void checkLines(String text) {
        int line = 1;
        int start = 0;
        while (start <= text.length()) {
            int end = start;
            while (end < text.length() && text.charAt(end) != '\n' && text.charAt(end) != '\r') {
                end++;
            }
            if (end - start > MAX_LINE && text.codePointCount(start, end) > MAX_LINE) {
                throw new Stop(DslError.of(
                        Kind.SIZE_LIMIT,
                        new Position(line, MAX_LINE + 1),
                        null,
                        "dsl.limit.line",
                        Integer.toString(line),
                        Integer.toString(MAX_LINE)));
            }
            start = text.startsWith("\r\n", end) ? end + 2 : end + 1;
            line++;
        }
    }

    /** 深さ・別名・タグを、位置の分かるうちに確かめる。別名の書いてある位置も集める。 */
    private static final class LimitingParser implements Parser {

        private final Parser parser;
        private final Set<String> collections = new HashSet<>();
        private final List<Position> aliasPositions = new ArrayList<>();
        private Event checked;
        private int depth;
        private int aliases;

        private LimitingParser(Parser parser) {
            this.parser = parser;
        }

        @Override
        public boolean checkEvent(Event.ID choice) {
            return peekEvent() != null && peekEvent().is(choice);
        }

        @Override
        public Event peekEvent() {
            return check(parser.peekEvent());
        }

        @Override
        public Event getEvent() {
            return check(parser.getEvent());
        }

        private Event check(Event event) {
            if (event == null || event == checked) {
                return event;
            }
            checked = event;
            Position position = positionOf(event.getStartMark());
            switch (event) {
                case ScalarEvent scalar -> {
                    rejectTag(scalar.getTag(), position);
                    // 同じ名前を付け直したら、後のものを指す
                    collections.remove(scalar.getAnchor());
                }
                case CollectionStartEvent start -> {
                    rejectTag(start.getTag(), position);
                    if (++depth > MAX_DEPTH) {
                        throw new Stop(DslError.of(
                                Kind.DEPTH_LIMIT, position, null, "dsl.limit.depth", Integer.toString(MAX_DEPTH)));
                    }
                    if (start.getAnchor() != null) {
                        collections.add(start.getAnchor());
                    }
                }
                case CollectionEndEvent _ -> depth--;
                case AliasEvent alias -> {
                    aliasPositions.add(position);
                    if (collections.contains(alias.getAnchor()) && ++aliases > MAX_ALIASES) {
                        throw new Stop(DslError.of(
                                Kind.ALIAS_LIMIT, position, null, "dsl.limit.alias", Integer.toString(MAX_ALIASES)));
                    }
                }
                default -> {
                    // 文書の始まりと終わり
                }
            }
            return event;
        }

        private static void rejectTag(String tag, Position position) {
            if (tag != null) {
                throw new Stop(
                        DslError.of(Kind.FORBIDDEN_TAG, position, null, "dsl.tag.forbidden", DslError.excerpt(tag)));
            }
        }
    }

    /** 別名を展開しながら、JSON の形にする。別名の先の中の誤りは、別名を書いた場所で示す。 */
    private static final class Converter {

        private static final JsonNodeFactory JSON = JsonNodeFactory.instance;
        private static final Set<String> TRUE = Set.of("true", "yes", "on");

        private final List<Position> aliasPositions;
        private final Map<Path, Position> positions = new HashMap<>();
        private final Set<Node> defined = Collections.newSetFromMap(new IdentityHashMap<>());
        private final Set<Node> open = Collections.newSetFromMap(new IdentityHashMap<>());
        private int nextAlias;
        private int nodes;

        private Converter(List<Position> aliasPositions) {
            this.aliasPositions = aliasPositions;
        }

        private Document convert(Node root) {
            return new Document(root == null ? JSON.nullNode() : node(root, Path.ROOT, null), positions);
        }

        /** @param inside 別名の先の中なら、別名を書いた位置 */
        private JsonNode node(Node node, Path path, Position inside) {
            Position position = inside == null ? positionOf(node) : inside;
            count(position);
            if (!open.add(node)) {
                throw new Stop(DslError.of(Kind.ALIAS_LIMIT, position, null, "dsl.limit.recursiveAlias"));
            }
            try {
                return switch (node) {
                    case MappingNode mapping -> mapping(mapping, path, inside);
                    case SequenceNode sequence -> sequence(sequence, path, inside);
                    case ScalarNode scalar -> scalar(scalar);
                    default -> throw new IllegalStateException(node.getNodeId().name());
                };
            } finally {
                open.remove(node);
            }
        }

        private ObjectNode mapping(MappingNode mapping, Path path, Position inside) {
            ObjectNode result = JSON.objectNode();
            for (NodeTuple tuple : mapping.getValue()) {
                Position keyAlias = alias(tuple.getKeyNode(), inside);
                Position position =
                        inside != null ? inside : keyAlias != null ? keyAlias : positionOf(tuple.getKeyNode());
                if (!(tuple.getKeyNode() instanceof ScalarNode key)) {
                    throw new Stop(DslError.of(Kind.SYNTAX, position, path, "dsl.yaml.keyNotScalar"));
                }
                count(position);
                Path child = path.child(key.getValue());
                if (result.has(key.getValue())) {
                    throw new Stop(DslError.of(
                            Kind.DUPLICATE_KEY,
                            position,
                            child,
                            "dsl.key.duplicate",
                            DslError.excerpt(key.getValue())));
                }
                positions.put(child, position);
                boolean aliased = alias(tuple.getValueNode(), inside) != null;
                result.set(
                        key.getValue(), node(tuple.getValueNode(), child, inside != null || aliased ? position : null));
            }
            return result;
        }

        private ArrayNode sequence(SequenceNode sequence, Path path, Position inside) {
            ArrayNode result = JSON.arrayNode();
            for (Node item : sequence.getValue()) {
                Path child = path.child(result.size());
                Position alias = alias(item, inside);
                Position itemInside = inside != null ? inside : alias;
                positions.put(child, itemInside == null ? positionOf(item) : itemInside);
                result.add(node(item, child, itemInside));
            }
            return result;
        }

        /** 名前を付けた要素が2度目に出てきたら、別名で書いたもの。書いた順に、集めた位置を使う。 */
        private Position alias(Node node, Position inside) {
            if (inside != null || node.getAnchor() == null || defined.add(node)) {
                return null;
            }
            return aliasPositions.get(nextAlias++);
        }

        private void count(Position position) {
            if (++nodes > MAX_NODES) {
                throw new Stop(DslError.of(
                        Kind.ALIAS_LIMIT, position, null, "dsl.limit.expandedNodes", Integer.toString(MAX_NODES)));
            }
        }

        /** YAML 1.1 の型で読む。60 進数・無限大・日付は、文字のままにする。 */
        private static JsonNode scalar(ScalarNode scalar) {
            String value = scalar.getValue();
            Tag tag = scalar.getTag();
            if (Tag.NULL.equals(tag)) {
                return JSON.nullNode();
            }
            if (Tag.BOOL.equals(tag)) {
                return JSON.booleanNode(TRUE.contains(value.toLowerCase(Locale.ROOT)));
            }
            try {
                if (Tag.INT.equals(tag)) {
                    return JSON.numberNode(integer(value.replace("_", "")));
                }
                if (Tag.FLOAT.equals(tag)) {
                    return JSON.numberNode(new BigDecimal(value.replace("_", "")));
                }
            } catch (NumberFormatException e) {
                // 数にできない書き方
            }
            return JSON.stringNode(value);
        }

        private static BigInteger integer(String text) {
            boolean negative = text.startsWith("-");
            String digits = negative || text.startsWith("+") ? text.substring(1) : text;
            BigInteger value;
            if (digits.startsWith("0b")) {
                value = new BigInteger(digits.substring(2), 2);
            } else if (digits.startsWith("0x")) {
                value = new BigInteger(digits.substring(2), 16);
            } else {
                value = new BigInteger(digits, digits.length() > 1 && digits.startsWith("0") ? 8 : 10);
            }
            return negative ? value.negate() : value;
        }
    }
}
