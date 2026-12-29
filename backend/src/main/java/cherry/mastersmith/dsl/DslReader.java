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

import cherry.mastersmith.common.config.AppProperties;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;
import tools.jackson.databind.ObjectMapper;

/** DSL を読んで検証し、モデルにする。どこから来た DSL も、信頼できないものとして同じ道を通す。 */
@Component
class DslReader {

    /** @param droppedMenuItems 深すぎるため落とした、メニューの項目の数 */
    record Dsl(DslModel model, String hash, int droppedMenuItems) {}

    static final class InvalidException extends Exception {

        private final transient List<DslError> errors;

        InvalidException(List<DslError> errors) {
            super(errors.getFirst().messageKey());
            this.errors = errors;
        }

        List<DslError> errors() {
            return errors;
        }
    }

    private final DslValidator validator;
    private final ObjectMapper objectMapper;
    private final long maxBytes;

    @Autowired
    DslReader(DslValidator validator, ObjectMapper objectMapper, AppProperties properties) {
        this(validator, objectMapper, properties.dsl().maxSize().toBytes());
    }

    DslReader(DslValidator validator, ObjectMapper objectMapper, long maxBytes) {
        this.validator = validator;
        this.objectMapper = objectMapper;
        this.maxBytes = maxBytes;
    }

    Dsl read(byte[] content) throws InvalidException {
        return read(content, true);
    }

    /** 起動時に、適用中の DSL を読む。深すぎるメニューは、誤りにせずに枝を落とす（DSL-032）。 */
    Dsl readApplied(byte[] content) throws InvalidException {
        return read(content, false);
    }

    private Dsl read(byte[] content, boolean checkMenuDepth) throws InvalidException {
        DslYaml.Document document;
        try {
            document = DslYaml.read(content, maxBytes);
        } catch (DslYaml.Rejected e) {
            throw new InvalidException(List.of(e.error()));
        }
        List<DslError> errors = validator.validate(document, checkMenuDepth);
        if (!errors.isEmpty()) {
            throw new InvalidException(errors);
        }
        DslModel model = objectMapper.treeToValue(document.json(), DslModel.class);
        int[] dropped = {0};
        if (!checkMenuDepth) {
            List<DslModel.Menu> menus = prune(model.menus(), 1, dropped);
            model = new DslModel(model.version(), menus, model.schemas());
        }
        return new Dsl(model, hash(content), dropped[0]);
    }

    /** 深すぎる項目と、そのために何も持たなくなった項目を落とす。 */
    private static List<DslModel.Menu> prune(List<DslModel.Menu> menus, int depth, int[] dropped) {
        List<DslModel.Menu> kept = new ArrayList<>();
        for (DslModel.Menu menu : menus) {
            List<DslModel.Menu> items = prune(menu.items(), depth + 1, dropped);
            if (depth > DslModel.MAX_MENU_DEPTH || (menu.table() == null && items.isEmpty())) {
                dropped[0]++;
            } else {
                kept.add(new DslModel.Menu(menu.label(), menu.icon(), menu.table(), items));
            }
        }
        return kept;
    }

    /** 受け取ったままのバイト列の識別（DSL-030） */
    static String hash(byte[] content) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(content));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
