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

import java.util.Map;
import org.yaml.snakeyaml.DumperOptions;
import org.yaml.snakeyaml.DumperOptions.FlowStyle;
import org.yaml.snakeyaml.Yaml;
import org.yaml.snakeyaml.nodes.MappingNode;
import org.yaml.snakeyaml.representer.Representer;

/** YAML を書く。1行にまとめたい対応は {@link Inline} で包む。引用符が要る名前には、自動で付く。 */
public final class YamlWriter {

    /** 1行（{@code { a: 1, b: 2 }}）で書く対応 */
    public record Inline(Map<String, Object> values) {}

    private YamlWriter() {}

    public static String write(Map<String, Object> document) {
        DumperOptions options = new DumperOptions();
        options.setDefaultFlowStyle(FlowStyle.BLOCK);
        options.setAllowUnicode(true);
        options.setIndent(2);
        options.setIndicatorIndent(2);
        options.setIndentWithIndicator(true);
        // 長い行を途中で折らない（差分を見やすくする）
        options.setWidth(Integer.MAX_VALUE);
        options.setSplitLines(false);
        // 同じ物を2か所で使っていても、別名（*id001）にしない。読みにくく、読み込むときの別名の上限にも触れる
        options.setDereferenceAliases(true);
        return new Yaml(new InlineRepresenter(options), options).dump(document);
    }

    private static final class InlineRepresenter extends Representer {

        InlineRepresenter(DumperOptions options) {
            super(options);
            representers.put(Inline.class, data -> {
                MappingNode node = (MappingNode) representData(((Inline) data).values());
                node.setFlowStyle(FlowStyle.FLOW);
                return node;
            });
        }
    }
}
