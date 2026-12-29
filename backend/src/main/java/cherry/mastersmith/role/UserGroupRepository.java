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
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;

interface UserGroupRepository extends JpaRepository<UserGroup, Long> {

    List<UserGroup> findAllByOrderByNameKeyAsc();

    Optional<UserGroup> findByNameKey(String nameKey);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select g from UserGroup g where g.id = :id")
    Optional<UserGroup> lockById(Long id);

    /** いつも同じ順で排他する。 */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select g from UserGroup g where g.id in :ids order by g.id")
    List<UserGroup> lockAllById(Collection<Long> ids);

    @Query("select g from UserGroup g where g.id in"
            + " (select m.id.groupId from UserGroupMember m where m.id.userId = :userId) order by g.nameKey")
    List<UserGroup> findByMember(Long userId);
}
