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
import cherry.mastersmith.common.error.ErrorCode;
import cherry.mastersmith.common.error.ProblemFactory;
import cherry.mastersmith.user.UserRepository;
import java.time.Clock;
import java.util.regex.Pattern;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.convert.converter.Converter;
import org.springframework.http.HttpMethod;
import org.springframework.security.authentication.AbstractAuthenticationToken;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.core.OAuth2Error;
import org.springframework.security.oauth2.core.OAuth2TokenValidatorResult;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.security.oauth2.server.resource.InvalidBearerTokenException;
import org.springframework.security.web.AuthenticationEntryPoint;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.access.AccessDeniedHandler;
import org.springframework.security.web.header.writers.ReferrerPolicyHeaderWriter.ReferrerPolicy;

/** アクセスの水準（COM-010）と、応答のヘッダー（COM-020）。 */
@Configuration
class SecurityConfig {

    private static final Pattern NUMBER = Pattern.compile("[0-9]{1,18}");

    /** 画面のフォントは同梱するため、外部の読み込みは要らない。 */
    private static final String CONTENT_SECURITY_POLICY =
            "default-src 'self'; img-src 'self' data:; font-src 'self' data:; "
                    + "object-src 'none'; base-uri 'self'; form-action 'self'; frame-ancestors 'none'";

    @Bean
    PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }

    @Bean
    JwtDecoder jwtDecoder(AppProperties properties, Clock clock) {
        NimbusJwtDecoder decoder = NimbusJwtDecoder.withSecretKey(
                        new SecretKeySpec(properties.auth().jwtKey(), "HmacSHA256"))
                .macAlgorithm(MacAlgorithm.HS256)
                .build();
        // 期限ちょうどは無効にする（標準の検証は、ちょうどを有効とし、60 秒の幅も持つ）
        decoder.setJwtValidator(
                jwt -> jwt.getExpiresAt() != null && clock.instant().isBefore(jwt.getExpiresAt())
                        ? OAuth2TokenValidatorResult.success()
                        : OAuth2TokenValidatorResult.failure(new OAuth2Error("invalid_token")));
        return decoder;
    }

    /** 管理者か・止められていないかは、トークンでなく今の内部DB の値で決める。 */
    private static Converter<Jwt, AbstractAuthenticationToken> converter(UserRepository users) {
        return jwt -> {
            String subject = jwt.getSubject();
            if (subject == null || !NUMBER.matcher(subject).matches()) {
                throw new InvalidBearerTokenException("subject");
            }
            return users.findById(Long.valueOf(subject))
                    .filter(user -> !user.isSuspended())
                    // パスワードを変えるなどして、すべての端末のログインを切った後のもの（AUT-015）
                    .filter(user -> jwt.getClaim(TokenService.VERSION) instanceof Number version
                            && version.intValue() == user.getSessionVersion())
                    .map(user -> new LoginUser.Authentication(new LoginUser(user.getId(), user.isAdmin())))
                    .orElseThrow(() -> new InvalidBearerTokenException("user"));
        };
    }

    @Bean
    SecurityFilterChain securityFilterChain(
            HttpSecurity http, UserRepository users, ProblemFactory problems, AuditService audit) {
        AuthenticationEntryPoint unauthenticated =
                (request, response, e) -> problems.write(request, response, ErrorCode.AUTHENTICATION_REQUIRED);
        AccessDeniedHandler denied = (request, response, e) -> {
            Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
            Long userId = authentication != null && authentication.getPrincipal() instanceof LoginUser user
                    ? user.id()
                    : null;
            audit.failure(
                    AuditEntry.of(AuditType.ACCESS_DENIED, userId)
                            .target(request.getMethod() + " " + request.getRequestURI()),
                    "NOT_ADMIN");
            problems.write(request, response, ErrorCode.ACCESS_DENIED);
        };
        return http
                // API は Cookie を使わない。Cookie を使う更新とログアウトは Origin を確かめる（COM-021）
                .csrf(AbstractHttpConfigurer::disable)
                .formLogin(AbstractHttpConfigurer::disable)
                .httpBasic(AbstractHttpConfigurer::disable)
                .logout(AbstractHttpConfigurer::disable)
                .requestCache(AbstractHttpConfigurer::disable)
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .authorizeHttpRequests(requests -> requests.requestMatchers(
                                HttpMethod.POST,
                                "/api/auth/login",
                                "/api/auth/session/refresh",
                                "/api/auth/session/logout",
                                "/api/registration/**",
                                "/api/password-reset/**")
                        .permitAll()
                        .requestMatchers(HttpMethod.GET, "/api/public-settings")
                        .permitAll()
                        .requestMatchers("/api/admin/**")
                        .hasRole("ADMIN")
                        .requestMatchers("/api/**")
                        .authenticated()
                        .requestMatchers("/actuator/health")
                        .permitAll()
                        .requestMatchers("/actuator/**")
                        .denyAll()
                        // 画面の入口と静的なファイル
                        .anyRequest()
                        .permitAll())
                .oauth2ResourceServer(server -> server.jwt(jwt -> jwt.jwtAuthenticationConverter(converter(users)))
                        .authenticationEntryPoint(unauthenticated)
                        .accessDeniedHandler(denied))
                .exceptionHandling(handling ->
                        handling.authenticationEntryPoint(unauthenticated).accessDeniedHandler(denied))
                .headers(headers -> headers.contentSecurityPolicy(csp -> csp.policyDirectives(CONTENT_SECURITY_POLICY))
                        .frameOptions(frame -> frame.deny())
                        .referrerPolicy(referrer -> referrer.policy(ReferrerPolicy.SAME_ORIGIN)))
                .build();
    }
}
