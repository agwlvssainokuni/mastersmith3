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
package cherry.mastersmith.auth;

import static org.assertj.core.api.Assertions.assertThat;

import cherry.mastersmith.support.ApiTest;
import cherry.mastersmith.user.User;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.TestPropertySource;

/** 初期管理者（AUT-020）。 */
@TestPropertySource(
        properties = {
            "ms.auth.initial-admin-email=Admin@example.com",
            "ms.auth.initial-admin-password=" + ApiTest.PASSWORD,
        })
class InitialAdminTest extends ApiTest {

    @Autowired
    InitialAdminRunner runner;

    @Test
    void 一度だけ作り_二度目は何も変えない() {
        runner.run(null);
        User created = users.findByEmail("admin@example.com").orElseThrow();
        assertThat(created.isAdmin()).isTrue();
        assertThat(login("admin@example.com", PASSWORD)).hasStatusOk();

        created.setPasswordHash("changed");
        users.save(created);
        runner.run(null);

        assertThat(users.findAll()).hasSize(1);
        assertThat(users.findByEmail("admin@example.com").orElseThrow().getPasswordHash())
                .isEqualTo("changed");
    }

    @Test
    void 有効な管理者がいないときは_管理者に戻す() {
        User user = createUser("admin@example.com", false);
        user.setSuspended(true);
        user.setPasswordHash("lost");
        users.save(user);

        runner.run(null);

        assertThat(users.findByEmail("admin@example.com").orElseThrow().isAdmin())
                .isTrue();
        assertThat(login("admin@example.com", PASSWORD)).hasStatusOk();
    }
}
