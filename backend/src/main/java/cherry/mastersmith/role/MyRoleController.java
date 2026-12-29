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

import cherry.mastersmith.auth.LoginUser;
import cherry.mastersmith.dsl.DslModel;
import cherry.mastersmith.dsl.DslModel.Label;
import cherry.mastersmith.role.Access.RoleRef;
import cherry.mastersmith.role.WorkRoleService.WorkRoleView;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** 自分の作業ロールと権限の API（ROL-030・ROL-032）。 */
@RestController
@RequestMapping("/api/me")
class MyRoleController {

    record WorkRoleRequest(Long roleId) {}

    record ColumnView(String name, Label label, MainLevel main) {}

    record TableView(
            String name,
            Label label,
            boolean view,
            MainLevel main,
            boolean create,
            boolean delete,
            List<ColumnView> columns) {}

    record SchemaView(
            String name, Label label, MainLevel main, boolean create, boolean delete, List<TableView> tables) {}

    /** @param role 作業ロール。無ければ null @param schemas 実効権限。DSL を適用していなければ空 */
    record PermissionsView(RoleRef role, List<SchemaView> schemas) {}

    private final WorkRoleService workRoles;
    private final AccessService access;

    MyRoleController(WorkRoleService workRoles, AccessService access) {
        this.workRoles = workRoles;
        this.access = access;
    }

    @GetMapping("/work-role")
    WorkRoleView workRole(@AuthenticationPrincipal LoginUser user) {
        return workRoles.view(user.id());
    }

    @PutMapping("/work-role")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void choose(@RequestBody WorkRoleRequest body, @AuthenticationPrincipal LoginUser user) {
        workRoles.choose(user.id(), body.roleId());
    }

    /** 実効権限だけを返し、設定そのものは見せない。 */
    @GetMapping("/permissions")
    PermissionsView permissions(@AuthenticationPrincipal LoginUser user) {
        Access mine = access.of(user.id());
        if (mine.role() == null || mine.model() == null) {
            return new PermissionsView(mine.role(), List.of());
        }
        Settings settings = mine.settings();
        return new PermissionsView(
                mine.role(),
                mine.model().schemas().entrySet().stream()
                        .map(schema -> {
                            Scope scope = Scope.schema(schema.getKey());
                            return new SchemaView(
                                    schema.getKey(),
                                    schema.getValue().label(),
                                    settings.main(scope).value(),
                                    settings.create(scope).value(),
                                    settings.delete(scope).value(),
                                    schema.getValue().tables().entrySet().stream()
                                            .map(table -> table(
                                                    settings,
                                                    Scope.table(schema.getKey(), table.getKey()),
                                                    table.getValue()))
                                            .toList());
                        })
                        .toList());
    }

    private static TableView table(Settings settings, Scope scope, DslModel.Table table) {
        return new TableView(
                scope.table(),
                table.label(),
                table.view(),
                settings.main(scope).value(),
                settings.create(scope).value(),
                settings.delete(scope).value(),
                table.columns().entrySet().stream()
                        .map(column -> new ColumnView(
                                column.getKey(),
                                column.getValue().label(),
                                settings.main(new Scope(scope.schema(), scope.table(), column.getKey()))
                                        .value()))
                        .toList());
    }
}
