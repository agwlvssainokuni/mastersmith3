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

import cherry.mastersmith.dsl.AppliedDsl;
import cherry.mastersmith.role.Access.RoleRef;
import cherry.mastersmith.target.TargetDatabase;
import org.springframework.stereotype.Service;

/** 作業ロールで使えるもの（ROL-011）。業務の API は、必ずここを通す。 */
@Service
public class AccessService {

    private final WorkRoleService workRoles;
    private final PermissionCache permissions;
    private final AppliedDsl applied;
    private final TargetDatabase database;

    AccessService(WorkRoleService workRoles, PermissionCache permissions, AppliedDsl applied, TargetDatabase database) {
        this.workRoles = workRoles;
        this.permissions = permissions;
        this.applied = applied;
        this.database = database;
    }

    public Access of(long userId) {
        RoleRef role = workRoles.current(userId);
        return new Access(
                role,
                applied.current().map(AppliedDsl.Applied::model).orElse(null),
                role == null ? Settings.NONE : permissions.settings(role.id()),
                database);
    }
}
