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
import cherry.mastersmith.role.GroupService.MemberView;
import cherry.mastersmith.role.RoleAssignment.SubjectType;
import cherry.mastersmith.user.User;
import cherry.mastersmith.user.UserRepository;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** ロールと割り当ての管理（ROL-003）。 */
@Service
class RoleService {

    /** @param users 割り当てた利用者の件数 @param groups 割り当てたグループの件数 */
    record RoleRow(long id, String name, long users, long groups) {}

    record GroupRef(long id, String name) {}

    /** グループを通してロールを持つ利用者。@param groups 通しているグループの名前 */
    record ViaGroup(MemberView user, List<String> groups) {}

    /** @param viaGroups 割り当てたグループに入っている利用者。直接の割り当てもある人を含む */
    record AssignmentsView(List<MemberView> users, List<GroupRef> groups, List<ViaGroup> viaGroups) {}

    /** 利用者が持つロール。@param direct 直接の割り当てがあるか @param groups 通しているグループの名前 */
    record HeldRole(long id, String name, boolean direct, List<String> groups) {}

    private final RoleRepository roles;
    private final RoleAssignmentRepository assignments;
    private final RolePermissionRepository permissions;
    private final WorkRoleRepository workRoles;
    private final UserGroupRepository groups;
    private final UserGroupMemberRepository members;
    private final UserRepository users;
    private final CacheRevision cacheRevision;
    private final AuditService audit;

    RoleService(
            RoleRepository roles,
            RoleAssignmentRepository assignments,
            RolePermissionRepository permissions,
            WorkRoleRepository workRoles,
            UserGroupRepository groups,
            UserGroupMemberRepository members,
            UserRepository users,
            CacheRevision cacheRevision,
            AuditService audit) {
        this.roles = roles;
        this.assignments = assignments;
        this.permissions = permissions;
        this.workRoles = workRoles;
        this.groups = groups;
        this.members = members;
        this.users = users;
        this.cacheRevision = cacheRevision;
        this.audit = audit;
    }

    @Transactional(readOnly = true)
    List<RoleRow> list() {
        List<RoleAssignment> all = assignments.findAll();
        return roles.findAllByOrderByIdAsc().stream()
                .map(role -> new RoleRow(
                        role.getId(),
                        role.getName(),
                        count(all, role.getId(), SubjectType.USER),
                        count(all, role.getId(), SubjectType.GROUP)))
                .toList();
    }

    private static long count(List<RoleAssignment> assignments, Long roleId, SubjectType type) {
        return assignments.stream()
                .filter(assignment -> assignment.getId().roleId().equals(roleId)
                        && assignment.getId().subjectType() == type)
                .count();
    }

    @Transactional
    void create(String rawName, Long actorUserId) {
        Names names = check(rawName, null);
        save(new Role(names));
        audit.success(AuditEntry.of(AuditType.ROLE_CREATED, actorUserId).target(names.name()));
    }

    @Transactional
    void rename(Long id, String rawName, Long actorUserId) {
        Role role = lock(id);
        Names names = check(rawName, id);
        String before = role.getName();
        if (names.name().equals(before)) {
            return;
        }
        role.rename(names);
        save(role);
        audit.success(AuditEntry.of(AuditType.ROLE_RENAMED, actorUserId)
                .target(names.name())
                .with("before", before)
                .with("after", names.name()));
    }

    private Names check(String rawName, Long id) {
        Names names = Names.require(rawName);
        roles.findByNameKey(names.key())
                .filter(other -> !other.getId().equals(id))
                .ifPresent(_ -> {
                    throw ApiException.validation("name", FieldError.DUPLICATE);
                });
        return names;
    }

    private void save(Role role) {
        try {
            roles.saveAndFlush(role);
        } catch (DataIntegrityViolationException _) {
            // 同じ名前のロールが、同時に作られた
            throw ApiException.validation("name", FieldError.DUPLICATE);
        }
    }

    private Role lock(Long id) {
        return roles.lockById(id).orElseThrow(ApiException::notFound);
    }

    /** 権限の設定と、このロールを指す作業ロールの選択も一緒に消す。 */
    @Transactional
    void delete(Long id, Long actorUserId) {
        Role role = lock(id);
        AuditEntry entry = AuditEntry.of(AuditType.ROLE_DELETED, actorUserId).target(role.getName());
        audit.recordFailure(entry, () -> {
            List<RoleAssignment> assigned = assignments.findByIdRoleId(id);
            if (!assigned.isEmpty()) {
                throw new ApiException(
                        ErrorCode.CONFLICT,
                        List.of(),
                        Map.of(
                                "reason",
                                "IN_USE",
                                "users",
                                count(assigned, id, SubjectType.USER),
                                "groups",
                                count(assigned, id, SubjectType.GROUP)),
                        null);
            }
        });
        workRoles.deleteByRole(id);
        int permissionCount = permissions.deleteByRole(id);
        roles.delete(role);
        cacheRevision.advanceAfterCommit();
        audit.success(entry.with("permissions", permissionCount));
    }

    // ---- 割り当て

    @Transactional(readOnly = true)
    AssignmentsView assignments(Long id) {
        roles.findById(id).orElseThrow(ApiException::notFound);
        Map<SubjectType, Set<Long>> ids = assignments.findByIdRoleId(id).stream()
                .collect(Collectors.groupingBy(
                        assignment -> assignment.getId().subjectType(),
                        Collectors.mapping(assignment -> assignment.getId().subjectId(), Collectors.toSet())));
        Set<Long> userIds = ids.getOrDefault(SubjectType.USER, Set.of());
        Set<Long> groupIds = ids.getOrDefault(SubjectType.GROUP, Set.of());
        List<User> allUsers = users.findAllByOrderByDisplayNameAscIdAsc();
        List<UserGroup> assigned = groups.findAllByOrderByNameKeyAsc().stream()
                .filter(group -> groupIds.contains(group.getId()))
                .toList();
        Map<Long, Set<Long>> groupsOfUser = members.findByIdGroupIdIn(groupIds).stream()
                .collect(Collectors.groupingBy(
                        member -> member.getId().userId(),
                        Collectors.mapping(member -> member.getId().groupId(), Collectors.toSet())));
        return new AssignmentsView(
                allUsers.stream()
                        .filter(user -> userIds.contains(user.getId()))
                        .map(MemberView::of)
                        .toList(),
                assigned.stream()
                        .map(group -> new GroupRef(group.getId(), group.getName()))
                        .toList(),
                allUsers.stream()
                        .filter(user -> groupsOfUser.containsKey(user.getId()))
                        .map(user -> new ViaGroup(
                                MemberView.of(user),
                                assigned.stream()
                                        .filter(group ->
                                                groupsOfUser.get(user.getId()).contains(group.getId()))
                                        .map(UserGroup::getName)
                                        .toList()))
                        .toList());
    }

    /** まとめて割り当てる。すでに割り当ててある相手は飛ばす。 */
    @Transactional
    void assign(Long id, List<Long> userIds, List<Long> groupIds, Long actorUserId) {
        Role role = lock(id);
        if (userIds.isEmpty() && groupIds.isEmpty()) {
            throw ApiException.validation("userIds", FieldError.REQUIRED);
        }
        if (!userIds.isEmpty()) {
            GroupService.requireAll("userIds", userIds, users.findAllById(userIds), User::getId)
                    .forEach(user -> assign(role, SubjectType.USER, user.getId(), user.getEmail(), actorUserId));
        }
        if (!groupIds.isEmpty()) {
            // 割り当てている間に、グループを消させない
            GroupService.requireAll("groupIds", groupIds, groups.lockAllById(groupIds), UserGroup::getId)
                    .forEach(group -> assign(role, SubjectType.GROUP, group.getId(), group.getName(), actorUserId));
        }
    }

    private void assign(Role role, SubjectType type, Long subjectId, String subjectName, Long actorUserId) {
        RoleAssignment.Id key = new RoleAssignment.Id(role.getId(), type, subjectId);
        if (!assignments.existsById(key)) {
            assignments.save(new RoleAssignment(key));
            audit.success(entry(AuditType.ROLE_ASSIGNED, role, type, subjectName, actorUserId));
        }
    }

    @Transactional
    void unassign(Long id, SubjectType type, Long subjectId, Long actorUserId) {
        Role role = lock(id);
        RoleAssignment assignment =
                assignments.findById(new RoleAssignment.Id(id, type, subjectId)).orElseThrow(ApiException::notFound);
        assignments.delete(assignment);
        String subjectName = switch (type) {
            case USER -> users.findById(subjectId).orElseThrow().getEmail();
            case GROUP -> groups.findById(subjectId).orElseThrow().getName();
        };
        audit.success(entry(AuditType.ROLE_UNASSIGNED, role, type, subjectName, actorUserId));
    }

    private static AuditEntry entry(
            AuditType auditType, Role role, SubjectType type, String subjectName, Long actorUserId) {
        return AuditEntry.of(auditType, actorUserId)
                .target(role.getName())
                .with(type == SubjectType.USER ? "user" : "group", subjectName);
    }

    /** 利用者が持つロールと、それぞれがどこから来たか。 */
    @Transactional(readOnly = true)
    List<HeldRole> heldBy(Long userId) {
        users.findById(userId).orElseThrow(ApiException::notFound);
        List<Role> held = roles.findHeldBy(userId);
        List<UserGroup> joined = groups.findByMember(userId);
        Set<RoleAssignment.Id> assigned = assignments
                .findByIdRoleIdIn(held.stream().map(Role::getId).toList())
                .stream()
                .map(RoleAssignment::getId)
                .collect(Collectors.toSet());
        return held.stream()
                .map(role -> new HeldRole(
                        role.getId(),
                        role.getName(),
                        assigned.contains(new RoleAssignment.Id(role.getId(), SubjectType.USER, userId)),
                        joined.stream()
                                .filter(group -> assigned.contains(
                                        new RoleAssignment.Id(role.getId(), SubjectType.GROUP, group.getId())))
                                .map(UserGroup::getName)
                                .toList()))
                .toList();
    }
}
