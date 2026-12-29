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
import cherry.mastersmith.common.error.ErrorCode;
import cherry.mastersmith.common.error.FieldError;
import cherry.mastersmith.role.RoleAssignment.SubjectType;
import cherry.mastersmith.user.User;
import cherry.mastersmith.user.UserRepository;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** グループの管理（ROL-002）。 */
@Service
class GroupService {

    /** @param members 所属の件数 @param roles 割り当てられているロールの名前 */
    record GroupView(long id, String name, long members, List<String> roles) {}

    record MemberView(long id, String displayName, String email, boolean suspended) {

        static MemberView of(User user) {
            return new MemberView(user.getId(), user.getDisplayName(), user.getEmail(), user.isSuspended());
        }
    }

    private final UserGroupRepository groups;
    private final UserGroupMemberRepository members;
    private final RoleRepository roles;
    private final RoleAssignmentRepository assignments;
    private final UserRepository users;
    private final AuditService audit;

    GroupService(
            UserGroupRepository groups,
            UserGroupMemberRepository members,
            RoleRepository roles,
            RoleAssignmentRepository assignments,
            UserRepository users,
            AuditService audit) {
        this.groups = groups;
        this.members = members;
        this.roles = roles;
        this.assignments = assignments;
        this.users = users;
        this.audit = audit;
    }

    @Transactional(readOnly = true)
    List<GroupView> list() {
        Map<Long, Long> counts = members.findAll().stream()
                .collect(Collectors.groupingBy(member -> member.getId().groupId(), Collectors.counting()));
        List<Role> allRoles = roles.findAllByOrderByIdAsc();
        List<RoleAssignment> all = assignments.findAll();
        return groups.findAllByOrderByNameKeyAsc().stream()
                .map(group -> new GroupView(
                        group.getId(),
                        group.getName(),
                        counts.getOrDefault(group.getId(), 0L),
                        allRoles.stream()
                                .filter(role -> all.stream()
                                        .anyMatch(assignment -> assignment
                                                .getId()
                                                .equals(new RoleAssignment.Id(
                                                        role.getId(), SubjectType.GROUP, group.getId()))))
                                .map(Role::getName)
                                .toList()))
                .toList();
    }

    @Transactional(readOnly = true)
    List<MemberView> members(Long id) {
        groups.findById(id).orElseThrow(ApiException::notFound);
        List<Long> ids = members.findByIdGroupId(id).stream()
                .map(member -> member.getId().userId())
                .toList();
        return users.findAllById(ids).stream()
                .sorted(Comparator.comparing(User::getDisplayName).thenComparing(User::getId))
                .map(MemberView::of)
                .toList();
    }

    @Transactional
    void create(String rawName, Long actorUserId) {
        Names names = check(rawName, null);
        save(new UserGroup(names));
        audit.success(AuditEntry.of(AuditType.GROUP_CREATED, actorUserId).target(names.name()));
    }

    @Transactional
    void rename(Long id, String rawName, Long actorUserId) {
        UserGroup group = lock(id);
        Names names = check(rawName, id);
        String before = group.getName();
        if (names.name().equals(before)) {
            return;
        }
        group.rename(names);
        save(group);
        audit.success(AuditEntry.of(AuditType.GROUP_RENAMED, actorUserId)
                .target(names.name())
                .with("before", before)
                .with("after", names.name()));
    }

    private Names check(String rawName, Long id) {
        Names names = Names.require(rawName);
        groups.findByNameKey(names.key())
                .filter(other -> !other.getId().equals(id))
                .ifPresent(_ -> {
                    throw ApiException.validation("name", FieldError.DUPLICATE);
                });
        return names;
    }

    private void save(UserGroup group) {
        try {
            groups.saveAndFlush(group);
        } catch (DataIntegrityViolationException _) {
            // 同じ名前のグループが、同時に作られた
            throw ApiException.validation("name", FieldError.DUPLICATE);
        }
    }

    private UserGroup lock(Long id) {
        return groups.lockById(id).orElseThrow(ApiException::notFound);
    }

    @Transactional
    void delete(Long id, Long actorUserId) {
        UserGroup group = lock(id);
        AuditEntry entry = AuditEntry.of(AuditType.GROUP_DELETED, actorUserId).target(group.getName());
        audit.recordFailure(entry, () -> {
            long memberCount = members.countByIdGroupId(id);
            long roleCount = assignments.countByIdSubjectTypeAndIdSubjectId(SubjectType.GROUP, id);
            if (memberCount > 0 || roleCount > 0) {
                throw new ApiException(
                        ErrorCode.CONFLICT,
                        List.of(),
                        Map.of("reason", "IN_USE", "members", memberCount, "roles", roleCount),
                        null);
            }
        });
        groups.delete(group);
        audit.success(entry);
    }

    /** すでに入っている人は飛ばす。 */
    @Transactional
    void addMembers(Long id, List<Long> userIds, Long actorUserId) {
        UserGroup group = lock(id);
        for (User user : requireAll("userIds", userIds, users.findAllById(userIds), User::getId)) {
            UserGroupMember.Id key = new UserGroupMember.Id(id, user.getId());
            if (!members.existsById(key)) {
                members.save(new UserGroupMember(key));
                audit.success(AuditEntry.of(AuditType.GROUP_MEMBER_ADDED, actorUserId)
                        .target(group.getName())
                        .with("user", user.getEmail()));
            }
        }
    }

    /** 選んだものが1つ以上あり、すべて見つかったことを確かめる。 */
    static <T> List<T> requireAll(String field, List<Long> ids, List<T> found, Function<T, Long> idOf) {
        if (ids.isEmpty()) {
            throw ApiException.validation(field, FieldError.REQUIRED);
        }
        if (!found.stream().map(idOf).collect(Collectors.toSet()).containsAll(ids)) {
            throw ApiException.validation(field, FieldError.NOT_FOUND);
        }
        return found;
    }

    @Transactional
    void removeMember(Long id, Long userId, Long actorUserId) {
        UserGroup group = lock(id);
        UserGroupMember member =
                members.findById(new UserGroupMember.Id(id, userId)).orElseThrow(ApiException::notFound);
        members.delete(member);
        audit.success(AuditEntry.of(AuditType.GROUP_MEMBER_REMOVED, actorUserId)
                .target(group.getName())
                .with("user", users.findById(userId).orElseThrow().getEmail()));
    }
}
