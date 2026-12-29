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
import cherry.mastersmith.common.security.OpaqueTokens;
import cherry.mastersmith.user.User;
import cherry.mastersmith.user.UserRepository;
import com.nimbusds.jose.jwk.source.ImmutableSecret;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Optional;
import java.util.UUID;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** アクセストークンとリフレッシュトークンの発行・更新・失効（AUT-010〜015）。 */
@Service
public class TokenService {

    /** 使用済みのトークンが届いても、盗まれたとみなさない時間。複数のタブの同時の更新を許す（AUT-012）。 */
    private static final Duration REUSE_GRACE = Duration.ofSeconds(10);

    /** ログインの世代を入れる項目 */
    static final String VERSION = "ver";

    /** 発行した組。refreshToken は Cookie だけで渡す。 */
    public record Issued(User user, String accessToken, Instant accessTokenExpiresAt, String refreshToken) {}

    /** 更新の結果。失効を取り消されないように、例外でなく値で返す。 */
    sealed interface Refreshed {
        record Success(Issued issued) implements Refreshed {}

        record Conflict() implements Refreshed {}

        record Failed() implements Refreshed {}
    }

    private final RefreshTokenRepository repository;
    private final UserRepository users;
    private final AuditService audit;
    private final JwtEncoder jwtEncoder;
    private final AppProperties.Auth properties;
    private final Clock clock;

    TokenService(
            RefreshTokenRepository repository,
            UserRepository users,
            AuditService audit,
            AppProperties properties,
            Clock clock) {
        this.repository = repository;
        this.users = users;
        this.audit = audit;
        this.properties = properties.auth();
        this.jwtEncoder = new NimbusJwtEncoder(new ImmutableSecret<>(this.properties.jwtKey()));
        this.clock = clock;
    }

    /** ログインで新しい系列を始める。 */
    @Transactional
    public Issued issue(User user) {
        return issue(user, UUID.randomUUID().toString());
    }

    private Issued issue(User user, String familyId) {
        Instant now = clock.instant().truncatedTo(ChronoUnit.MICROS);
        String refreshToken = OpaqueTokens.create();
        repository.save(new RefreshToken(
                user.getId(), familyId, OpaqueTokens.hash(refreshToken), now, now.plus(properties.refreshTokenTtl())));

        Instant accessExpiresAt = now.plus(properties.accessTokenTtl());
        JwtClaimsSet claims = JwtClaimsSet.builder()
                .subject(Long.toString(user.getId()))
                .claim(VERSION, user.getSessionVersion())
                .issuedAt(now)
                .expiresAt(accessExpiresAt)
                .build();
        String accessToken = jwtEncoder
                .encode(JwtEncoderParameters.from(
                        JwsHeader.with(MacAlgorithm.HS256).build(), claims))
                .getTokenValue();
        return new Issued(user, accessToken, accessExpiresAt, refreshToken);
    }

    @Transactional
    Refreshed refresh(String refreshToken) {
        Instant now = clock.instant();
        Optional<Owned> found = lock(refreshToken);
        if (found.isEmpty()) {
            return new Refreshed.Failed();
        }
        RefreshToken token = found.get().token();
        User user = found.get().user();
        if (token.getRevokedAt() != null || !now.isBefore(token.getExpiresAt())) {
            return new Refreshed.Failed();
        }
        if (token.getUsedAt() != null) {
            if (!now.isAfter(token.getUsedAt().plus(REUSE_GRACE))) {
                return new Refreshed.Conflict();
            }
            Long userId = token.getUserId();
            repository.revokeFamily(token.getFamilyId(), now);
            audit.success(AuditEntry.of(AuditType.TOKEN_REUSED, userId));
            return new Refreshed.Failed();
        }
        if (user.isSuspended()) {
            return new Refreshed.Failed();
        }
        token.use(now);
        return new Refreshed.Success(issue(user, token.getFamilyId()));
    }

    /** ログアウト。その系列を失効させ、利用者の ID を返す。 */
    @Transactional
    Optional<Long> revoke(String refreshToken) {
        return lock(refreshToken).map(owned -> {
            Long userId = owned.token().getUserId();
            repository.revokeFamily(owned.token().getFamilyId(), clock.instant());
            return userId;
        });
    }

    /**
     * その利用者のすべての端末のログインを切る（AUT-015）。渡してあるアクセストークンも使えなくなる。
     *
     * <p>それまでの変更を書き出してから、永続化の状態を空にする。利用者をこの後で使うなら、読み直すこと。
     */
    @Transactional
    public void revokeAll(Long userId) {
        users.endSessions(userId);
        repository.revokeAll(userId, clock.instant());
    }

    private record Owned(User user, RefreshToken token) {}

    /** 先に利用者を排他する。まとめての失効と重なったときに、作ったばかりのトークンが失効から漏れるのを防ぐ。 */
    private Optional<Owned> lock(String refreshToken) {
        if (refreshToken == null || refreshToken.isBlank()) {
            return Optional.empty();
        }
        String hash = OpaqueTokens.hash(refreshToken);
        return repository
                .findUserId(hash)
                .flatMap(users::lockById)
                .flatMap(user -> repository.lockByTokenHash(hash).map(token -> new Owned(user, token)));
    }
}
