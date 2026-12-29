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
package cherry.mastersmith.navigation;

import cherry.mastersmith.auth.LoginUser;
import cherry.mastersmith.dsl.DslModel;
import cherry.mastersmith.dsl.DslModel.Label;
import cherry.mastersmith.dsl.DslModel.Menu;
import cherry.mastersmith.dsl.DslModel.TableRef;
import cherry.mastersmith.role.Access;
import cherry.mastersmith.role.AccessService;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** 業務のメニュー（ROL-031）。 */
@RestController
@RequestMapping("/api/me/navigation")
class NavigationController {

    /** メニューが1つも無い理由 */
    enum Reason {
        /** DSL を適用していないか、メニューが空 */
        NOT_CONFIGURED,
        NOTHING_VISIBLE
    }

    /** @param table 開くテーブル。見出しだけの項目なら null */
    record Item(Label label, String icon, TableRef table, List<Item> items) {}

    /** @param reason 項目があれば null */
    record NavigationView(Reason reason, List<Item> items) {}

    /** 画面の部品にあるアイコンの名前 */
    private static final Set<String> ICONS = Set.of(
            "menu",
            "chevron-down",
            "chevron-up",
            "close",
            "check",
            "bell",
            "user",
            "search",
            "edit",
            "trash",
            "download",
            "settings",
            "home",
            "list",
            "info",
            "success",
            "warning",
            "danger",
            "mail",
            "users",
            "shield",
            "table",
            "view",
            "folder");

    private final AccessService access;

    NavigationController(AccessService access) {
        this.access = access;
    }

    @GetMapping
    NavigationView navigation(@AuthenticationPrincipal LoginUser user) {
        Access mine = access.of(user.id());
        if (mine.model() == null || mine.model().menus().isEmpty()) {
            return new NavigationView(Reason.NOT_CONFIGURED, List.of());
        }
        List<Item> items = visible(mine.model().menus(), mine);
        return new NavigationView(items.isEmpty() ? Reason.NOTHING_VISIBLE : null, items);
    }

    private static List<Item> visible(List<Menu> menus, Access access) {
        return menus.stream()
                .map(menu -> visible(menu, access))
                .filter(Objects::nonNull)
                .toList();
    }

    /** @return 自分も子も見えなければ null */
    private static Item visible(Menu menu, Access access) {
        TableRef table = menu.table();
        boolean opens = table != null && access.canSee(table.schema(), table.name());
        List<Item> items = visible(menu.items(), access);
        if (!opens && items.isEmpty()) {
            return null;
        }
        return new Item(menu.label(), icon(menu, opens, access.model()), opens ? table : null, items);
    }

    private static String icon(Menu menu, boolean opens, DslModel model) {
        if (menu.icon() != null && ICONS.contains(menu.icon())) {
            return menu.icon();
        }
        if (!opens) {
            return "folder";
        }
        return model.table(menu.table().schema(), menu.table().name())
                        .orElseThrow()
                        .view()
                ? "view"
                : "table";
    }
}
