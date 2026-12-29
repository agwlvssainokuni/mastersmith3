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

import jakarta.persistence.LockModeType;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;

interface RoleRepository extends JpaRepository<Role, Long> {

    /** 作った順 */
    List<Role> findAllByOrderByIdAsc();

    Optional<Role> findByNameKey(String nameKey);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select r from Role r where r.id = :id")
    Optional<Role> lockById(Long id);

    /** いつも同じ順で排他する。 */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select r from Role r order by r.id")
    List<Role> lockAll();

    /** 直接か、入っているグループを通して持つロール。作った順（ROL-003・ROL-030） */
    @Query("select r from Role r where exists (select 1 from RoleAssignment a where a.id.roleId = r.id and ("
            + "(a.id.subjectType = USER and a.id.subjectId = :userId) or (a.id.subjectType = GROUP"
            + " and a.id.subjectId in (select m.id.groupId from UserGroupMember m where m.id.userId = :userId))))"
            + " order by r.id")
    List<Role> findHeldBy(Long userId);
}
