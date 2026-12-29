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

import cherry.mastersmith.audit.AuditEntry;
import cherry.mastersmith.audit.AuditService;
import cherry.mastersmith.audit.AuditType;
import cherry.mastersmith.common.config.CacheRevision;
import cherry.mastersmith.common.error.ApiException;
import cherry.mastersmith.common.error.FieldError;
import cherry.mastersmith.dsl.AppliedDsl;
import cherry.mastersmith.dsl.DslModel;
import cherry.mastersmith.dsl.DslModel.Label;
import cherry.mastersmith.role.Settings.Effective;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** ロールの権限の設定（ROL-020・ROL-021）。 */
@Service
class PermissionService {

    /** 変える項目 */
    enum Field {
        MAIN,
        CREATE,
        DELETE
    }

    /** 実効の値と、それを決めた設定の階層。どこにも設定が無ければ、階層は null */
    record EffectiveView(String value, Scope.Level level) {}

    record ColumnView(
            String name,
            Label label,
            String type,
            boolean primaryKey,
            boolean foreignKey,
            MainLevel main,
            EffectiveView effective) {}

    record TableView(
            String name,
            Label label,
            boolean view,
            MainLevel main,
            Boolean create,
            Boolean delete,
            EffectiveView effective,
            EffectiveView effectiveCreate,
            EffectiveView effectiveDelete,
            List<ColumnView> columns) {}

    record SchemaView(
            String name,
            Label label,
            MainLevel main,
            Boolean create,
            Boolean delete,
            EffectiveView effective,
            EffectiveView effectiveCreate,
            EffectiveView effectiveDelete,
            List<TableView> tables) {}

    /** 適用中の DSL に無い名前への設定 */
    record OrphanView(
            long id, String role, String scope, Scope.Level level, MainLevel main, Boolean create, Boolean delete) {}

    private final RoleRepository roles;
    private final RolePermissionRepository permissions;
    private final AppliedDsl applied;
    private final CacheRevision cacheRevision;
    private final AuditService audit;

    PermissionService(
            RoleRepository roles,
            RolePermissionRepository permissions,
            AppliedDsl applied,
            CacheRevision cacheRevision,
            AuditService audit) {
        this.roles = roles;
        this.permissions = permissions;
        this.applied = applied;
        this.cacheRevision = cacheRevision;
        this.audit = audit;
    }

    private DslModel model() {
        return applied.current().map(AppliedDsl.Applied::model).orElse(null);
    }

    // ---- 見る

    /** 設定した値と実効の値を、スキーマ → テーブル → カラムの木で返す。DSL を適用していなければ空 */
    @Transactional(readOnly = true)
    List<SchemaView> tree(Long roleId) {
        roles.findById(roleId).orElseThrow(ApiException::notFound);
        Settings settings = new Settings(permissions.findByRoleId(roleId).stream()
                .collect(Collectors.toMap(RolePermission::scope, RolePermission::setting)));
        DslModel model = model();
        return model == null
                ? List.of()
                : model.schemas().entrySet().stream()
                        .map(entry -> schemaView(entry.getKey(), entry.getValue(), settings))
                        .toList();
    }

    private static SchemaView schemaView(String name, DslModel.Schema schema, Settings settings) {
        Scope scope = Scope.schema(name);
        Setting setting = settings.of(scope);
        return new SchemaView(
                name,
                schema.label(),
                setting.main(),
                setting.create(),
                setting.delete(),
                main(settings.main(scope)),
                auxiliary(settings.create(scope)),
                auxiliary(settings.delete(scope)),
                schema.tables().entrySet().stream()
                        .map(entry -> tableView(name, entry.getKey(), entry.getValue(), settings))
                        .toList());
    }

    private static TableView tableView(String schema, String name, DslModel.Table table, Settings settings) {
        Scope scope = Scope.table(schema, name);
        Setting setting = settings.of(scope);
        return new TableView(
                name,
                table.label(),
                table.view(),
                setting.main(),
                setting.create(),
                setting.delete(),
                main(settings.main(scope)),
                auxiliary(settings.create(scope)),
                auxiliary(settings.delete(scope)),
                table.columns().entrySet().stream()
                        .map(entry -> {
                            Scope column = new Scope(schema, name, entry.getKey());
                            return new ColumnView(
                                    entry.getKey(),
                                    entry.getValue().label(),
                                    entry.getValue().dbType().name(),
                                    table.primaryKey().contains(entry.getKey()),
                                    table.foreignKeys().stream()
                                            .anyMatch(key -> key.columns().contains(entry.getKey())),
                                    settings.of(column).main(),
                                    main(settings.main(column)));
                        })
                        .toList());
    }

    private static EffectiveView main(Effective<MainLevel> effective) {
        return view(effective.value().name(), effective);
    }

    private static EffectiveView auxiliary(Effective<Boolean> effective) {
        return view(describe(effective.value()), effective);
    }

    private static EffectiveView view(String value, Effective<?> effective) {
        return new EffectiveView(
                value, effective.source() == null ? null : effective.source().level());
    }

    // ---- 変える

    /**
     * 選んだ対象に、同じ値をまとめて付ける。全部成功するか、全部取り消すか。
     *
     * @param value 主権限なら NONE・READ・FULL、補助権限なら ALLOW・DENY。未設定に戻すときは null
     */
    @Transactional
    void change(Long roleId, List<Scope> scopes, Field field, String value, Long actorUserId) {
        Role role = roles.lockById(roleId).orElseThrow(ApiException::notFound);
        if (scopes.isEmpty()) {
            throw ApiException.validation("scopes", FieldError.REQUIRED);
        }
        if (field == null) {
            throw ApiException.validation("field", FieldError.REQUIRED);
        }
        DslModel model = model();
        for (Scope scope : scopes) {
            if (field != Field.MAIN && scope.level() == Scope.Level.COLUMN) {
                throw ApiException.validation("scopes", FieldError.NOT_ALLOWED);
            }
            if (!scope.existsIn(model)) {
                throw ApiException.notFound();
            }
            if (Stream.of(scope.schema(), scope.table(), scope.column())
                    .anyMatch(name -> name.length() > RolePermission.MAX_NAME)) {
                throw ApiException.validation("scopes", FieldError.TOO_LONG);
            }
            RolePermission permission =
                    permissions.findOne(roleId, scope).orElseGet(() -> new RolePermission(roleId, scope));
            Setting before = permission.setting();
            Setting after = switch (field) {
                case MAIN -> new Setting(level(value), before.create(), before.delete());
                case CREATE -> new Setting(before.main(), allowed(value), before.delete());
                case DELETE -> new Setting(before.main(), before.create(), allowed(value));
            };
            if (after.equals(before)) {
                continue;
            }
            permission.set(after);
            if (after.isUnset()) {
                permissions.delete(permission);
            } else {
                permissions.save(permission);
            }
            record(role, scope, field, before, after, actorUserId);
        }
        cacheRevision.advanceAfterCommit();
    }

    private void record(Role role, Scope scope, Field field, Setting before, Setting after, Long actorUserId) {
        audit.success(AuditEntry.of(AuditType.ROLE_PERMISSION_CHANGED, actorUserId)
                .target(role.getName())
                .with("scope", scope.toString())
                .with("field", field)
                .with("before", describe(field, before))
                .with("after", describe(field, after)));
    }

    private static MainLevel level(String value) {
        if (value == null) {
            return null;
        }
        return Arrays.stream(MainLevel.values())
                .filter(level -> level.name().equals(value))
                .findFirst()
                .orElseThrow(() -> ApiException.validation("value", FieldError.INVALID_VALUE));
    }

    private static Boolean allowed(String value) {
        return switch (value) {
            case null -> null;
            case "ALLOW" -> true;
            case "DENY" -> false;
            default -> throw ApiException.validation("value", FieldError.INVALID_VALUE);
        };
    }

    private static String describe(Field field, Setting setting) {
        return switch (field) {
            case MAIN -> setting.main() == null ? "UNSET" : setting.main().name();
            case CREATE -> describe(setting.create());
            case DELETE -> describe(setting.delete());
        };
    }

    private static String describe(Boolean value) {
        return value == null ? "UNSET" : value ? "ALLOW" : "DENY";
    }

    // ---- 対象が無くなった権限（ROL-021）

    @Transactional(readOnly = true)
    List<OrphanView> orphans() {
        DslModel model = model();
        Map<Long, String> names = roles.findAll().stream().collect(Collectors.toMap(Role::getId, Role::getName));
        return permissions.findAll().stream()
                .filter(permission -> !permission.scope().existsIn(model))
                .sorted(Comparator.comparing(RolePermission::getRoleId).thenComparing(RolePermission::scope))
                .map(permission -> new OrphanView(
                        permission.getId(),
                        names.get(permission.getRoleId()),
                        permission.scope().toString(),
                        permission.scope().level(),
                        permission.setting().main(),
                        permission.setting().create(),
                        permission.setting().delete()))
                .toList();
    }

    /** 一覧を見た後に対象が戻っていたら、その設定は消さない。 */
    @Transactional
    void deleteOrphans(List<Long> ids, Long actorUserId) {
        Map<Long, Role> locked = roles.lockAll().stream().collect(Collectors.toMap(Role::getId, Function.identity()));
        DslModel model = model();
        List<RolePermission> targets = new ArrayList<>(permissions.findAllById(ids));
        targets.removeIf(permission -> permission.scope().existsIn(model));
        for (RolePermission permission : targets) {
            permissions.delete(permission);
            for (Field field : Field.values()) {
                Setting before = permission.setting();
                if (!describe(field, before).equals(describe(field, Setting.UNSET))) {
                    record(
                            locked.get(permission.getRoleId()),
                            permission.scope(),
                            field,
                            before,
                            Setting.UNSET,
                            actorUserId);
                }
            }
        }
        cacheRevision.advanceAfterCommit();
    }
}
