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
package cherry.mastersmith.dsl;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

interface DslRevisionRepository extends JpaRepository<DslRevision, Long> {

    @Query("select r from DslRevision r where r.singleton = 1")
    Optional<DslRevision> findPreview();

    @Query("select max(r.id) from DslRevision r where r.singleton is null")
    Optional<Long> findAppliedId();

    /** 適用の新しい順 */
    @Query("select r from DslRevision r where r.singleton is null order by r.id desc")
    List<DslRevision> findHistory();

    @Query("select r from DslRevision r where r.singleton is null and r.id = :id")
    Optional<DslRevision> findApplied(long id);

    /** 見ていたプレビューのままなら、適用した版にする。@return 変えた行の数。置き換わっていれば 0 */
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("""
            update DslRevision r set r.singleton = null, r.appliedBy = :userId, r.appliedAt = :now
            where r.previewId = :previewId and r.singleton = 1
            """)
    int apply(String previewId, long userId, Instant now);
}
