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

import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

interface RolePermissionRepository extends JpaRepository<RolePermission, Long> {

    List<RolePermission> findByRoleId(Long roleId);

    @Query("select p from RolePermission p where p.roleId = :roleId and p.schemaName = :#{#scope.schema()}"
            + " and p.tableName = :#{#scope.table()} and p.columnName = :#{#scope.column()}")
    Optional<RolePermission> findOne(Long roleId, Scope scope);

    @Modifying(flushAutomatically = true)
    @Query("delete from RolePermission p where p.roleId = :roleId")
    int deleteByRole(Long roleId);
}
