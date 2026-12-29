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

import java.util.Collection;
import java.util.List;
import org.springframework.security.authentication.AbstractAuthenticationToken;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;

/** ログインしている人。要求のたびに内部DB の値から作る（COM-010）。 */
public record LoginUser(long id, boolean admin) {

    static final class Authentication extends AbstractAuthenticationToken {

        private final transient LoginUser user;

        Authentication(LoginUser user) {
            super(authorities(user));
            this.user = user;
            setAuthenticated(true);
        }

        private static Collection<GrantedAuthority> authorities(LoginUser user) {
            return user.admin() ? List.of(new SimpleGrantedAuthority("ROLE_ADMIN")) : List.of();
        }

        @Override
        public Object getCredentials() {
            return null;
        }

        @Override
        public Object getPrincipal() {
            return user;
        }

        @Override
        public String getName() {
            return Long.toString(user.id());
        }
    }
}
