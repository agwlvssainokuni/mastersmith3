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
import cherry.mastersmith.common.error.ErrorCode;
import cherry.mastersmith.common.error.FieldError;
import cherry.mastersmith.common.security.OpaqueTokens;
import cherry.mastersmith.common.yaml.YamlReader;
import cherry.mastersmith.common.yaml.YamlReader.Entry;
import cherry.mastersmith.common.yaml.YamlWriter;
import cherry.mastersmith.dsl.AppliedDsl;
import cherry.mastersmith.dsl.DslModel;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.ObjectMapper;

/** 権限の YAML の出力と取込（ROL-040・ROL-041）。書式は mastersmith2 と同じ。 */
@Service
class RoleYamlService {

    enum Action {
        CREATE,
        REPLACE
    }

    enum Kind {
        ADDED,
        CHANGED,
        REMOVED
    }

    /** @param before 前の設定。無ければ null @param after 後の設定。無くなるなら null */
    record Change(Kind kind, String scope, Setting before, Setting after) {}

    /** ファイルにあるロール1つの変わり方 */
    record RoleChange(String name, Action action, List<Change> changes) {}

    /** 適用中の DSL に無い名前 */
    record Warning(String location, int line, String scope) {}

    /**
     * 調べた結果。変わる設定の一覧（ロールを合わせて）と警告の一覧は、それぞれ {@link #SHOWN} 件までで、件数はすべてを数えたもの。
     *
     * @param revision 実行のときに渡す値。ファイルの内容・今の権限・適用中の DSL を表す
     * @param untouched ファイルに無く、変わらないロールの名前
     */
    record Preview(
            String revision,
            int created,
            int replaced,
            int added,
            int changed,
            int removed,
            List<RoleChange> roles,
            List<String> untouched,
            int warningCount,
            List<Warning> warnings) {}

    /** @param roles 名前の鍵ごとの、ロールの設定。ファイルに書いてある順 */
    private record Parsed(Map<String, ParsedRole> roles, List<Warning> warnings) {}

    private record ParsedRole(Names names, Map<Scope, Setting> settings) {}

    /** 今のロールと、その設定 */
    private record Current(List<Role> roles, Map<Long, Map<Scope, RolePermission>> permissions) {

        Map<Scope, RolePermission> of(Role role) {
            return role == null ? Map.of() : permissions.getOrDefault(role.getId(), Map.of());
        }

        Role byKey(String key) {
            return roles.stream()
                    .filter(role -> role.getNameKey().equals(key))
                    .findFirst()
                    .orElse(null);
        }
    }

    static final int SHOWN = 500;

    private static final Set<String> LEVELS =
            Arrays.stream(MainLevel.values()).map(Enum::name).collect(Collectors.toUnmodifiableSet());

    private final RoleRepository roles;
    private final RolePermissionRepository permissions;
    private final AppliedDsl applied;
    private final CacheRevision cacheRevision;
    private final AuditService audit;
    private final ObjectMapper objectMapper;

    RoleYamlService(
            RoleRepository roles,
            RolePermissionRepository permissions,
            AppliedDsl applied,
            CacheRevision cacheRevision,
            AuditService audit,
            ObjectMapper objectMapper) {
        this.roles = roles;
        this.permissions = permissions;
        this.applied = applied;
        this.cacheRevision = cacheRevision;
        this.audit = audit;
        this.objectMapper = objectMapper;
    }

    private Current current(List<Role> all) {
        return new Current(
                all,
                permissions.findAll().stream()
                        .collect(Collectors.groupingBy(
                                RolePermission::getRoleId,
                                Collectors.toMap(RolePermission::scope, Function.identity()))));
    }

    // ---- 出力

    @Transactional(readOnly = true)
    String export(Long actorUserId) {
        Current current = current(roles.findAllByOrderByIdAsc());
        Map<String, Object> byName = new LinkedHashMap<>();
        int count = 0;
        for (Role role : current.roles()) {
            Map<Scope, RolePermission> settings = new TreeMap<>(current.of(role));
            byName.put(role.getName(), document(settings));
            count += settings.size();
        }
        Map<String, Object> document = new LinkedHashMap<>();
        document.put("version", 1);
        document.put("roles", byName);
        audit.success(AuditEntry.of(AuditType.ROLES_EXPORTED, actorUserId)
                .with("roles", byName.size())
                .with("permissions", count));
        return YamlWriter.write(document);
    }

    /** 並べた設定を、スキーマ → テーブル → カラムの入れ子にする。上の階層に設定が無くても、場所は作る。 */
    private static Map<String, Object> document(Map<Scope, RolePermission> settings) {
        Map<String, Object> role = new LinkedHashMap<>();
        settings.forEach((scope, permission) -> {
            Setting setting = permission.setting();
            Map<String, Object> schema = child(child(role, "schemas"), scope.schema());
            if (scope.level() == Scope.Level.COLUMN) {
                child(child(child(schema, "tables"), scope.table()), "columns")
                        .put(scope.column(), setting.main().name());
                return;
            }
            Map<String, Object> target =
                    scope.level() == Scope.Level.SCHEMA ? schema : child(child(schema, "tables"), scope.table());
            if (setting.main() != null) {
                target.put("main", setting.main().name());
            }
            if (setting.create() != null) {
                target.put("create", setting.create());
            }
            if (setting.delete() != null) {
                target.put("delete", setting.delete());
            }
        });
        return role;
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> child(Map<String, Object> parent, String name) {
        return (Map<String, Object>) parent.computeIfAbsent(name, _ -> new LinkedHashMap<String, Object>());
    }

    // ---- 取込

    /** 何も変えずに、変わるものを調べる。 */
    @Transactional(readOnly = true)
    Preview preview(byte[] content) {
        AppliedDsl.Applied dsl = applied.current().orElse(null);
        return shortened(compare(content, parse(content, model(dsl)), current(roles.findAllByOrderByIdAsc()), dsl));
    }

    private static DslModel model(AppliedDsl.Applied dsl) {
        return dsl == null ? null : dsl.model();
    }

    /** @param revision 調べたときに返した値。内容・権限・DSL のどれかが変わっていれば、何もせずに断る */
    @Transactional
    void replace(byte[] content, String revision, Long actorUserId) {
        AuditEntry entry = AuditEntry.of(AuditType.ROLES_IMPORTED, actorUserId);
        Preview done = audit.recordFailure(entry, () -> {
            Current current = current(roles.lockAll());
            AppliedDsl.Applied dsl = applied.current().orElse(null);
            Parsed parsed = parse(content, model(dsl));
            Preview preview = compare(content, parsed, current, dsl);
            if (!preview.revision().equals(revision)) {
                throw new ApiException(ErrorCode.REVISION_CHANGED);
            }
            parsed.roles().forEach((key, role) -> apply(role, current.byKey(key), current));
            return preview;
        });
        cacheRevision.advanceAfterCommit();
        audit.success(entry.with("created", done.created())
                .with("replaced", done.replaced())
                .with("added", done.added())
                .with("changed", done.changed())
                .with("removed", done.removed())
                .with(
                        "roles",
                        done.roles().stream()
                                .filter(role -> role.action() == Action.CREATE
                                        || !role.changes().isEmpty())
                                .toList()));
    }

    private void apply(ParsedRole wanted, Role existing, Current current) {
        Long roleId =
                existing != null ? existing.getId() : create(wanted.names()).getId();
        Map<Scope, RolePermission> before = current.of(existing);
        before.forEach((scope, permission) -> {
            Setting after = wanted.settings().get(scope);
            if (after == null) {
                permissions.delete(permission);
            } else if (!after.equals(permission.setting())) {
                permission.set(after);
            }
        });
        wanted.settings().forEach((scope, setting) -> {
            if (!before.containsKey(scope)) {
                RolePermission permission = new RolePermission(roleId, scope);
                permission.set(setting);
                permissions.save(permission);
            }
        });
    }

    private Role create(Names names) {
        try {
            return roles.saveAndFlush(new Role(names));
        } catch (DataIntegrityViolationException _) {
            // 確かめた後に、同じ名前のロールが作られた
            throw new ApiException(ErrorCode.REVISION_CHANGED);
        }
    }

    private Preview compare(byte[] content, Parsed parsed, Current current, AppliedDsl.Applied dsl) {
        List<RoleChange> result = new ArrayList<>();
        parsed.roles().forEach((key, wanted) -> {
            Role existing = current.byKey(key);
            Map<Scope, RolePermission> before = current.of(existing);
            List<Change> changes = new ArrayList<>();
            Set<Scope> scopes = new TreeSet<>(before.keySet());
            scopes.addAll(wanted.settings().keySet());
            for (Scope scope : scopes) {
                Setting old = before.containsKey(scope) ? before.get(scope).setting() : null;
                Setting now = wanted.settings().get(scope);
                if (old == null) {
                    changes.add(new Change(Kind.ADDED, scope.toString(), null, now));
                } else if (now == null) {
                    changes.add(new Change(Kind.REMOVED, scope.toString(), old, null));
                } else if (!now.equals(old)) {
                    changes.add(new Change(Kind.CHANGED, scope.toString(), old, now));
                }
            }
            result.add(new RoleChange(
                    existing == null ? wanted.names().name() : existing.getName(),
                    existing == null ? Action.CREATE : Action.REPLACE,
                    changes));
        });
        return new Preview(
                revision(content, current, dsl),
                (int) result.stream()
                        .filter(role -> role.action() == Action.CREATE)
                        .count(),
                (int) result.stream()
                        .filter(role -> role.action() == Action.REPLACE)
                        .count(),
                count(result, Kind.ADDED),
                count(result, Kind.CHANGED),
                count(result, Kind.REMOVED),
                result,
                current.roles().stream()
                        .filter(role -> !parsed.roles().containsKey(role.getNameKey()))
                        .map(Role::getName)
                        .toList(),
                parsed.warnings().size(),
                parsed.warnings());
    }

    private static int count(List<RoleChange> roles, Kind kind) {
        return (int) roles.stream()
                .flatMap(role -> role.changes().stream())
                .filter(change -> change.kind() == kind)
                .count();
    }

    private static Preview shortened(Preview preview) {
        List<RoleChange> shown = new ArrayList<>();
        int rest = SHOWN;
        for (RoleChange role : preview.roles()) {
            List<Change> changes = role.changes().stream().limit(rest).toList();
            rest -= changes.size();
            shown.add(new RoleChange(role.name(), role.action(), changes));
        }
        return new Preview(
                preview.revision(),
                preview.created(),
                preview.replaced(),
                preview.added(),
                preview.changed(),
                preview.removed(),
                shown,
                preview.untouched(),
                preview.warningCount(),
                preview.warnings().stream().limit(SHOWN).toList());
    }

    private String revision(byte[] content, Current current, AppliedDsl.Applied dsl) {
        List<Object> state = new ArrayList<>();
        state.add(OpaqueTokens.hash(new String(content, StandardCharsets.UTF_8)));
        state.add(dsl == null ? 0 : dsl.revisionId());
        for (Role role : current.roles()) {
            state.add(List.of(role.getId(), role.getName()));
            new TreeMap<>(current.of(role)).forEach((scope, permission) -> {
                state.add(scope);
                state.add(permission.setting());
            });
        }
        return OpaqueTokens.hash(objectMapper.writeValueAsString(state));
    }

    // ---- 読む

    private static Parsed parse(byte[] content, DslModel model) {
        YamlReader yaml = new YamlReader();
        Map<String, ParsedRole> parsed = new LinkedHashMap<>();
        List<Warning> warnings = new ArrayList<>();
        Entry root = yaml.read(content, "version", "roles");
        if (root != null) {
            String version = root.requiredText("version");
            if (version != null && !version.equals("1")) {
                root.problem("version", FieldError.UNSUPPORTED_VERSION);
            } else {
                readRoles(root, model, parsed, warnings);
            }
        }
        yaml.throwIfInvalid();
        return new Parsed(parsed, warnings);
    }

    private static void readRoles(Entry root, DslModel model, Map<String, ParsedRole> parsed, List<Warning> warnings) {
        if (!root.has("roles")) {
            root.problem("roles", FieldError.REQUIRED);
            return;
        }
        Entry roles = root.openEntry("roles");
        if (roles == null) {
            return;
        }
        for (String rawName : roles.names()) {
            Names names = Names.of(rawName);
            Entry role = roles.entry(rawName, "schemas");
            if (names.problem() != null) {
                roles.problem(rawName, names.problem());
            } else if (role != null) {
                Map<Scope, Setting> settings = new HashMap<>();
                readSchemas(role, model, settings, warnings);
                if (parsed.putIfAbsent(names.key(), new ParsedRole(names, settings)) != null) {
                    roles.problem(rawName, FieldError.DUPLICATE);
                }
            }
        }
    }

    private static void readSchemas(Entry role, DslModel model, Map<Scope, Setting> settings, List<Warning> warnings) {
        Entry schemas = role.openEntry("schemas");
        for (String name : names(schemas)) {
            Entry schema = schemas.entry(name, "main", "create", "delete", "tables");
            if (schema == null) {
                continue;
            }
            put(Scope.schema(name), setting(schema), schema, model, settings, warnings);
            Entry tables = schema.openEntry("tables");
            for (String tableName : names(tables)) {
                Entry table = tables.entry(tableName, "main", "create", "delete", "columns");
                if (table == null) {
                    continue;
                }
                put(Scope.table(name, tableName), setting(table), table, model, settings, warnings);
                Entry columns = table.openEntry("columns");
                for (String columnName : names(columns)) {
                    if (columns.isEntry(columnName)) {
                        // カラムには補助権限が無いので、主権限の値だけを書く
                        columns.problem(columnName, FieldError.NOT_ALLOWED);
                        continue;
                    }
                    String main = columns.choice(columnName, LEVELS);
                    if (main != null) {
                        put(
                                new Scope(name, tableName, columnName),
                                new Setting(MainLevel.valueOf(main), null, null),
                                columns,
                                model,
                                settings,
                                warnings);
                    }
                }
            }
        }
    }

    /** 対象の名前。使えない名前は誤りにして除く。 */
    private static List<String> names(Entry entry) {
        List<String> result = new ArrayList<>();
        if (entry != null) {
            for (String name : entry.names()) {
                if (name.isEmpty()) {
                    entry.problem(name, FieldError.REQUIRED);
                } else if (name.length() > RolePermission.MAX_NAME) {
                    entry.problem(name, FieldError.TOO_LONG);
                } else if (name.indexOf('\0') >= 0) {
                    entry.problem(name, FieldError.INVALID_CHARACTER);
                } else {
                    result.add(name);
                }
            }
        }
        return result;
    }

    private static Setting setting(Entry entry) {
        String main = entry.choice("main", LEVELS);
        return new Setting(main == null ? null : MainLevel.valueOf(main), entry.bool("create"), entry.bool("delete"));
    }

    private static void put(
            Scope scope,
            Setting setting,
            Entry entry,
            DslModel model,
            Map<Scope, Setting> settings,
            List<Warning> warnings) {
        if (setting.isUnset()) {
            return;
        }
        settings.put(scope, setting);
        if (!scope.existsIn(model)) {
            boolean column = scope.level() == Scope.Level.COLUMN;
            warnings.add(new Warning(
                    column ? entry.path() + "." + scope.column() : entry.path(),
                    column ? entry.line(scope.column()) : entry.line(),
                    scope.toString()));
        }
    }
}
