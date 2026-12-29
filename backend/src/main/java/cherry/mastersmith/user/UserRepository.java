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
package cherry.mastersmith.user;

import jakarta.persistence.LockModeType;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

public interface UserRepository extends JpaRepository<User, Long> {

    Optional<User> findByEmail(String email);

    boolean existsByAdminTrueAndSuspendedFalse();

    /** ログイン・更新・失効を、利用者ごとに1つずつ行うための排他。ほかの行より先に取る */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select u from User u where u.id = :id")
    Optional<User> lockById(Long id);

    /** ログインの世代を進める。前の世代のアクセストークンは、次の要求から使えない（AUT-015）。 */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("update User u set u.sessionVersion = u.sessionVersion + 1 where u.id = :id")
    int endSessions(Long id);

    List<User> findAllByOrderByDisplayNameAscIdAsc();

    /** @param text 小文字にそろえた、氏名かメールアドレスの一部。空ならすべて */
    @Query("select u from User u where locate(:text, lower(u.displayName)) > 0 or locate(:text, u.email) > 0"
            + " or :text = ''")
    Page<User> search(String text, Pageable pageable);

    /** 有効な管理者の行を、いつも同じ順で排他する。人数を変える操作は、必ずこれを先に呼ぶ（USR-021）。 */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select u from User u where u.admin = true and u.suspended = false order by u.id")
    List<User> lockActiveAdmins();
}
