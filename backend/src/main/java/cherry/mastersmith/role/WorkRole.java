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

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/** 利用者が選んだ作業ロール（ROL-030）。割り当てを外されても残す。 */
@Entity
@Table(name = "work_roles")
class WorkRole {

    @Id
    private Long userId;

    @Column(nullable = false)
    private Long roleId;

    protected WorkRole() {}

    WorkRole(Long userId, Long roleId) {
        this.userId = userId;
        this.roleId = roleId;
    }

    Long getRoleId() {
        return roleId;
    }
}
