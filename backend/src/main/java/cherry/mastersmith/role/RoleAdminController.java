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
import cherry.mastersmith.common.error.ApiException;
import cherry.mastersmith.common.error.FieldError;
import cherry.mastersmith.role.GroupService.MemberView;
import cherry.mastersmith.role.PermissionService.Field;
import cherry.mastersmith.role.PermissionService.OrphanView;
import cherry.mastersmith.role.PermissionService.SchemaView;
import cherry.mastersmith.role.RoleAssignment.SubjectType;
import cherry.mastersmith.role.RoleService.AssignmentsView;
import cherry.mastersmith.role.RoleService.HeldRole;
import cherry.mastersmith.role.RoleService.RoleRow;
import cherry.mastersmith.role.RoleYamlService.Preview;
import cherry.mastersmith.user.UserRepository;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

/** ロール・割り当て・権限の API（管理者だけ）。 */
@RestController
@RequestMapping("/api/admin")
class RoleAdminController {

    record NameRequest(String name) {}

    record AssignRequest(List<Long> userIds, List<Long> groupIds) {}

    /** @param table スキーマなら null @param column スキーマかテーブルなら null */
    record ScopeRequest(String schema, String table, String column) {

        Scope toScope() {
            boolean columnOnly = (table == null || table.isEmpty()) && column != null && !column.isEmpty();
            if (schema == null || schema.isEmpty() || columnOnly) {
                throw ApiException.validation("scopes", FieldError.INVALID_VALUE);
            }
            return new Scope(schema, table, column);
        }
    }

    record ChangeRequest(List<ScopeRequest> scopes, Field field, String value) {}

    record IdsRequest(List<Long> ids) {}

    private static final MediaType YAML = new MediaType("application", "yaml", StandardCharsets.UTF_8);

    private final RoleService roles;
    private final PermissionService permissions;
    private final RoleYamlService yaml;
    private final UserRepository users;

    RoleAdminController(RoleService roles, PermissionService permissions, RoleYamlService yaml, UserRepository users) {
        this.roles = roles;
        this.permissions = permissions;
        this.yaml = yaml;
        this.users = users;
    }

    private static <T> List<T> orEmpty(List<T> values) {
        return values == null ? List.of() : values;
    }

    // ---- ロールと割り当て

    @GetMapping("/roles")
    List<RoleRow> list() {
        return roles.list();
    }

    @PostMapping("/roles")
    @ResponseStatus(HttpStatus.CREATED)
    void create(@RequestBody NameRequest body, @AuthenticationPrincipal LoginUser user) {
        roles.create(body.name(), user.id());
    }

    @PutMapping("/roles/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void rename(@PathVariable long id, @RequestBody NameRequest body, @AuthenticationPrincipal LoginUser user) {
        roles.rename(id, body.name(), user.id());
    }

    @DeleteMapping("/roles/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void delete(@PathVariable long id, @AuthenticationPrincipal LoginUser user) {
        roles.delete(id, user.id());
    }

    @GetMapping("/roles/{id}/assignments")
    AssignmentsView assignments(@PathVariable long id) {
        return roles.assignments(id);
    }

    @PostMapping("/roles/{id}/assignments")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void assign(@PathVariable long id, @RequestBody AssignRequest body, @AuthenticationPrincipal LoginUser user) {
        roles.assign(id, orEmpty(body.userIds()), orEmpty(body.groupIds()), user.id());
    }

    @DeleteMapping("/roles/{id}/assignments/{type}/{subjectId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void unassign(
            @PathVariable long id,
            @PathVariable SubjectType type,
            @PathVariable long subjectId,
            @AuthenticationPrincipal LoginUser user) {
        roles.unassign(id, type, subjectId, user.id());
    }

    /** 割り当てる人や、グループに入れる人を選ぶための、利用者の全員 */
    @GetMapping("/user-choices")
    List<MemberView> userChoices() {
        return users.findAllByOrderByDisplayNameAscIdAsc().stream()
                .map(MemberView::of)
                .toList();
    }

    @GetMapping("/users/{userId}/roles")
    List<HeldRole> heldBy(@PathVariable long userId) {
        return roles.heldBy(userId);
    }

    // ---- 権限

    @GetMapping("/roles/{id}/permissions")
    List<SchemaView> tree(@PathVariable long id) {
        return permissions.tree(id);
    }

    @PutMapping("/roles/{id}/permissions")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void change(@PathVariable long id, @RequestBody ChangeRequest body, @AuthenticationPrincipal LoginUser user) {
        permissions.change(
                id,
                orEmpty(body.scopes()).stream().map(ScopeRequest::toScope).toList(),
                body.field(),
                body.value(),
                user.id());
    }

    /** 適用中の DSL に無い名前への設定（ROL-021） */
    @GetMapping("/roles/orphans")
    List<OrphanView> orphans() {
        return permissions.orphans();
    }

    @PostMapping("/roles/orphans/delete")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void deleteOrphans(@RequestBody IdsRequest body, @AuthenticationPrincipal LoginUser user) {
        permissions.deleteOrphans(orEmpty(body.ids()), user.id());
    }

    // ---- YAML

    @GetMapping("/roles/export")
    ResponseEntity<String> export(@AuthenticationPrincipal LoginUser user) {
        return ResponseEntity.ok()
                .contentType(YAML)
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"roles.yaml\"")
                .body(yaml.export(user.id()));
    }

    @PostMapping("/roles/import/preview")
    Preview previewImport(@RequestParam MultipartFile file) throws IOException {
        return yaml.preview(file.getBytes());
    }

    @PostMapping("/roles/import")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void replace(
            @RequestParam MultipartFile file, @RequestParam String revision, @AuthenticationPrincipal LoginUser user)
            throws IOException {
        yaml.replace(file.getBytes(), revision, user.id());
    }
}
