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
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.test.context.TestPropertySource;

/** ログインなしで使える API の、回数の上限（COM-022）。 */
@TestPropertySource(properties = "ms.auth.requests-per-minute=3")
class RequestLimitTest extends ApiTest {

    @Test
    void 上限を超えると_正しいパスワードでも断り_ほかの_API_は使える() {
        createUser("taro@example.com", false);
        String token = tokenOf("taro@example.com");
        assertThat(login("taro@example.com", "wrong password")).hasStatus(401);
        // ログインのほかの入口も、同じ数え方に入る
        assertThat(post("/api/registration/verify", null, Map.of("token", "unknown")))
                .hasStatus(404);

        assertThat(login("taro@example.com", PASSWORD))
                .hasStatus(429)
                .bodyJson()
                .extractingPath("$.code")
                .isEqualTo("TOO_MANY_REQUESTS");
        assertThat(get("/api/me/preferences", token)).hasStatusOk();
    }
}
