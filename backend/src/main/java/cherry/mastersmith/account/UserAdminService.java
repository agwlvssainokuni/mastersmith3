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
package cherry.mastersmith.account;

import cherry.mastersmith.audit.AuditEntry;
import cherry.mastersmith.audit.AuditService;
import cherry.mastersmith.audit.AuditType;
import cherry.mastersmith.auth.LoginLocks;
import cherry.mastersmith.auth.TokenService;
import cherry.mastersmith.common.error.ApiException;
import cherry.mastersmith.common.error.FieldError;
import cherry.mastersmith.common.web.PageView;
import cherry.mastersmith.user.User;
import cherry.mastersmith.user.UserInput;
import cherry.mastersmith.user.UserRepository;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 利用者の管理（USR-020〜022）。 */
@Service
class UserAdminService {

    /** @param failureCount ログインに続けて失敗している回数 */
    record UserRow(
            long id,
            String email,
            String displayName,
            boolean admin,
            boolean suspended,
            int failureCount,
            Instant lockedUntil,
            String language,
            Instant registeredAt,
            Instant lastLoginAt) {}

    private final UserRepository users;
    private final LoginLocks locks;
    private final TokenService tokens;
    private final AuditService audit;

    UserAdminService(UserRepository users, LoginLocks locks, TokenService tokens, AuditService audit) {
        this.users = users;
        this.locks = locks;
        this.tokens = tokens;
        this.audit = audit;
    }

    @Transactional(readOnly = true)
    PageView<UserRow> list(String text, int page) {
        Page<User> found = users.search(
                text.replace("\0", "").strip().toLowerCase(Locale.ROOT),
                PageView.request(page, Sort.by("displayName", "id")));
        Map<Long, LoginLocks.State> states = locks.states(found.map(User::getId).toList());
        return PageView.of(found, user -> {
            LoginLocks.State state = states.get(user.getId());
            return new UserRow(
                    user.getId(),
                    user.getEmail(),
                    user.getDisplayName(),
                    user.isAdmin(),
                    user.isSuspended(),
                    state.failureCount(),
                    state.lockedUntil(),
                    user.getLanguage(),
                    user.getRegisteredAt(),
                    user.getLastLoginAt());
        });
    }

    private User require(Long id) {
        return users.findById(id).orElseThrow(ApiException::notFound);
    }

    @Transactional
    void update(Long id, String rawDisplayName, String language, Long actorUserId) {
        User user = require(id);
        AuditEntry entry = AuditEntry.of(AuditType.USER_UPDATED, actorUserId).target(user.getEmail());
        audit.recordFailure(entry, () -> update(user, rawDisplayName, language, entry));
    }

    private void update(User user, String rawDisplayName, String language, AuditEntry entry) {
        List<FieldError> errors = new ArrayList<>();
        String displayName = UserInput.displayName(rawDisplayName, errors);
        UserInput.choice("language", language, UserInput.LANGUAGES, errors);
        if (!errors.isEmpty()) {
            throw ApiException.validation(errors);
        }
        List<String> changed = new ArrayList<>();
        if (!Objects.equals(user.getDisplayName(), displayName)) {
            changed.add("displayName");
        }
        if (!Objects.equals(user.getLanguage(), language)) {
            changed.add("language");
        }
        if (changed.isEmpty()) {
            return;
        }
        user.setDisplayName(displayName);
        user.setLanguage(language);
        audit.success(entry.with("changed", changed));
    }

    @Transactional
    void setAdmin(Long id, boolean admin, Long actorUserId) {
        List<User> activeAdmins = users.lockActiveAdmins();
        User user = require(id);
        AuditEntry entry = AuditEntry.of(admin ? AuditType.ADMIN_GRANTED : AuditType.ADMIN_REVOKED, actorUserId)
                .target(user.getEmail());
        audit.recordFailure(entry, () -> {
            if (!admin && id.equals(actorUserId)) {
                throw ApiException.conflict("SELF_OPERATION");
            }
            if (user.isAdmin() == admin) {
                throw ApiException.conflict("NO_CHANGE");
            }
            if (!admin) {
                requireOtherAdmin(activeAdmins, user);
            }
        });
        user.setAdmin(admin);
        audit.success(entry);
    }

    @Transactional
    void setSuspended(Long id, boolean suspended, Long actorUserId) {
        List<User> activeAdmins = users.lockActiveAdmins();
        User user = require(id);
        AuditEntry entry = AuditEntry.of(suspended ? AuditType.USER_SUSPENDED : AuditType.USER_RESUMED, actorUserId)
                .target(user.getEmail());
        audit.recordFailure(entry, () -> {
            if (suspended && id.equals(actorUserId)) {
                throw ApiException.conflict("SELF_OPERATION");
            }
            if (user.isSuspended() == suspended) {
                throw ApiException.conflict("NO_CHANGE");
            }
            if (suspended) {
                requireOtherAdmin(activeAdmins, user);
            }
        });
        user.setSuspended(suspended);
        audit.success(entry);
        if (suspended) {
            tokens.revokeAll(id);
        }
    }

    /** 自分は対象にできないため、ここで断るのは、2人の管理者が同時に互いを外そうとしたときだけ。 */
    private static void requireOtherAdmin(List<User> activeAdmins, User target) {
        boolean active = target.isAdmin() && !target.isSuspended();
        if (active && activeAdmins.stream().allMatch(admin -> admin.getId().equals(target.getId()))) {
            throw ApiException.conflict("LAST_ADMIN");
        }
    }

    @Transactional
    void resetLoginFailures(Long id, Long actorUserId) {
        User user = require(id);
        AuditEntry entry =
                AuditEntry.of(AuditType.LOGIN_FAILURES_RESET, actorUserId).target(user.getEmail());
        audit.recordFailure(entry, () -> {
            if (!locks.reset(id)) {
                throw ApiException.conflict("NO_CHANGE");
            }
        });
        audit.success(entry);
    }
}
