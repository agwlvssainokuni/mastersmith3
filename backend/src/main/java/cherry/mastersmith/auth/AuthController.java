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

import cherry.mastersmith.audit.AuditEntry;
import cherry.mastersmith.audit.AuditService;
import cherry.mastersmith.audit.AuditType;
import cherry.mastersmith.common.config.AppProperties;
import cherry.mastersmith.common.error.ApiException;
import cherry.mastersmith.common.error.ErrorCode;
import cherry.mastersmith.common.error.FieldError;
import jakarta.servlet.http.HttpServletRequest;
import java.net.URI;
import java.util.ArrayList;
import java.util.List;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.CookieValue;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;

/** ログイン・トークンの更新・ログアウト（AUT-001・AUT-012・AUT-014）。 */
@RestController
@RequestMapping("/api/auth")
class AuthController {

    record LoginRequest(String email, String password) {
        @Override
        public String toString() {
            return "LoginRequest[***]";
        }
    }

    private final LoginService loginService;
    private final TokenService tokens;
    private final AuditService audit;
    private final RequestLimiter limiter;
    private final SessionResponses responses;
    private final AppProperties properties;

    AuthController(
            LoginService loginService,
            TokenService tokens,
            AuditService audit,
            RequestLimiter limiter,
            SessionResponses responses,
            AppProperties properties) {
        this.loginService = loginService;
        this.tokens = tokens;
        this.audit = audit;
        this.limiter = limiter;
        this.responses = responses;
        this.properties = properties;
    }

    @PostMapping("/login")
    ResponseEntity<SessionResponses.SessionView> login(@RequestBody LoginRequest body, HttpServletRequest request) {
        limiter.check(request);
        List<FieldError> errors = new ArrayList<>();
        if (body.email() == null || body.email().isBlank()) {
            errors.add(new FieldError("email", FieldError.REQUIRED));
        }
        if (body.password() == null || body.password().isEmpty()) {
            errors.add(new FieldError("password", FieldError.REQUIRED));
        }
        if (!errors.isEmpty()) {
            throw ApiException.validation(errors);
        }
        return loginService
                .login(body.email(), body.password())
                .map(responses::of)
                .orElseThrow(() -> new ApiException(ErrorCode.AUTHENTICATION_FAILED));
    }

    @PostMapping("/session/refresh")
    ResponseEntity<SessionResponses.SessionView> refresh(
            @CookieValue(name = SessionResponses.COOKIE, required = false) String refreshToken,
            @RequestHeader(name = HttpHeaders.ORIGIN, required = false) String origin) {
        checkOrigin(origin);
        return switch (tokens.refresh(refreshToken)) {
            case TokenService.Refreshed.Success success -> responses.of(success.issued());
            case TokenService.Refreshed.Conflict _ -> throw new ApiException(ErrorCode.REFRESH_CONFLICT);
            case TokenService.Refreshed.Failed _ -> throw new ApiException(ErrorCode.REFRESH_FAILED);
        };
    }

    @PostMapping("/session/logout")
    ResponseEntity<Void> logout(
            @CookieValue(name = SessionResponses.COOKIE, required = false) String refreshToken,
            @RequestHeader(name = HttpHeaders.ORIGIN, required = false) String origin) {
        checkOrigin(origin);
        tokens.revoke(refreshToken).ifPresent(userId -> audit.success(AuditEntry.of(AuditType.LOGOUT, userId)));
        return responses.cleared();
    }

    /** Cookie を使う API は、自分のサイトの画面からの要求だけを受け付ける（COM-021）。 */
    private void checkOrigin(String origin) {
        String own = ServletUriComponentsBuilder.fromCurrentRequestUri()
                .replacePath(null)
                .build()
                .toUriString();
        if (origin == null || !(origin.equals(own) || origin.equals(originOf(properties.baseUrl())))) {
            throw new ApiException(ErrorCode.ORIGIN_NOT_ALLOWED);
        }
    }

    private static String originOf(String url) {
        URI uri = URI.create(url);
        return uri.getScheme() + "://" + uri.getAuthority();
    }
}
