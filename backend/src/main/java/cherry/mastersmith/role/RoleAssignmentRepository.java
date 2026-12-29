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

import cherry.mastersmith.role.RoleAssignment.SubjectType;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

interface RoleAssignmentRepository extends JpaRepository<RoleAssignment, RoleAssignment.Id> {

    List<RoleAssignment> findByIdRoleId(Long roleId);

    List<RoleAssignment> findByIdRoleIdIn(List<Long> roleIds);

    long countByIdSubjectTypeAndIdSubjectId(SubjectType subjectType, Long subjectId);
}
