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

import cherry.mastersmith.common.config.AppProperties;
import java.time.Duration;
import java.time.Instant;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseCookie;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Component;

/** ログインした状態にする応答。リフレッシュトークンは Cookie だけで渡す（AUT-011）。 */
@Component
public class SessionResponses {

    static final String COOKIE = "ms_refresh";

    public record SessionView(String accessToken, Instant expiresAt, UserView user) {}

    private final Duration refreshTokenTtl;

    SessionResponses(AppProperties properties) {
        this.refreshTokenTtl = properties.auth().refreshTokenTtl();
    }

    public ResponseEntity<SessionView> of(TokenService.Issued issued) {
        return ResponseEntity.ok()
                .header(HttpHeaders.SET_COOKIE, cookie(issued.refreshToken(), refreshTokenTtl))
                .body(new SessionView(issued.accessToken(), issued.accessTokenExpiresAt(), UserView.of(issued.user())));
    }

    ResponseEntity<Void> cleared() {
        return ResponseEntity.noContent()
                .header(HttpHeaders.SET_COOKIE, cookie("", Duration.ZERO))
                .build();
    }

    private static String cookie(String value, Duration maxAge) {
        return ResponseCookie.from(COOKIE, value)
                .httpOnly(true)
                .secure(true)
                .sameSite("Strict")
                .path("/api/auth/session")
                .maxAge(maxAge)
                .build()
                .toString();
    }
}
