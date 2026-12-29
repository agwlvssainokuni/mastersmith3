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
import cherry.mastersmith.common.error.ApiException;
import cherry.mastersmith.common.error.FieldError;
import cherry.mastersmith.role.Access.RoleRef;
import cherry.mastersmith.user.UserRepository;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 作業ロール（ROL-030）。 */
@Service
class WorkRoleService {

    /** @param current 使っているロール。1つも持たなければ null @param roles 持っているロール（作った順） */
    record WorkRoleView(RoleRef current, List<RoleRef> roles) {}

    private final RoleRepository roles;
    private final WorkRoleRepository workRoles;
    private final UserRepository users;
    private final AuditService audit;

    WorkRoleService(RoleRepository roles, WorkRoleRepository workRoles, UserRepository users, AuditService audit) {
        this.roles = roles;
        this.workRoles = workRoles;
        this.users = users;
        this.audit = audit;
    }

    /** 選んだロールを今は持っていなければ、持っているうちの最も古いもの。覚えている選択は変えない。 */
    private Role choose(long userId, List<Role> held) {
        Long chosen = workRoles.findById(userId).map(WorkRole::getRoleId).orElse(null);
        return held.stream()
                .filter(role -> role.getId().equals(chosen))
                .findFirst()
                .orElse(held.isEmpty() ? null : held.getFirst());
    }

    private static RoleRef ref(Role role) {
        return role == null ? null : new RoleRef(role.getId(), role.getName());
    }

    /** @return ロールを1つも持たなければ null */
    @Transactional(readOnly = true)
    RoleRef current(long userId) {
        return ref(choose(userId, roles.findHeldBy(userId)));
    }

    @Transactional(readOnly = true)
    WorkRoleView view(long userId) {
        List<Role> held = roles.findHeldBy(userId);
        return new WorkRoleView(
                ref(choose(userId, held)),
                held.stream().map(WorkRoleService::ref).toList());
    }

    @Transactional
    void choose(long userId, Long roleId) {
        if (roleId == null) {
            throw ApiException.validation("roleId", FieldError.REQUIRED);
        }
        // 同じ人の選択は、1つずつ行う
        users.lockById(userId).orElseThrow(ApiException::notFound);
        List<Role> held = roles.findHeldBy(userId);
        Role before = choose(userId, held);
        Role after = held.stream()
                .filter(role -> role.getId().equals(roleId))
                .findFirst()
                .orElseThrow(() -> ApiException.conflict("ROLE_NOT_ASSIGNED"));
        workRoles.save(new WorkRole(userId, roleId));
        if (!after.equals(before)) {
            audit.success(AuditEntry.of(AuditType.WORK_ROLE_SWITCHED, userId)
                    .target(after.getName())
                    .with("before", before.getName())
                    .with("after", after.getName()));
        }
    }
}
