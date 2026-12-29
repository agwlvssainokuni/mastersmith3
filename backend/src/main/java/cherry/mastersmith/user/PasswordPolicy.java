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

import cherry.mastersmith.common.config.AppProperties;
import cherry.mastersmith.common.error.FieldError;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;
import org.springframework.core.io.ClassPathResource;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;

/** パスワードの決まりとハッシュ（USR-001）。 */
@Component
public class PasswordPolicy {

    /** bcrypt が見る長さの上限 */
    private static final int MAX_BYTES = 72;

    private final PasswordEncoder encoder;
    private final int minLength;
    private final Set<String> common;
    private final String dummyHash;

    PasswordPolicy(PasswordEncoder encoder, AppProperties properties) {
        this.encoder = encoder;
        this.minLength = properties.auth().passwordMinLength();
        this.common = loadCommon();
        this.dummyHash = encoder.encode("dummy-password-for-timing");
    }

    private static Set<String> loadCommon() {
        try (BufferedReader reader = new BufferedReader(new InputStreamReader(
                new ClassPathResource("security/common-passwords.txt").getInputStream(), StandardCharsets.UTF_8))) {
            return reader.lines()
                    .filter(line -> !line.isBlank() && !line.startsWith("#"))
                    .collect(Collectors.toSet());
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /** 新しいパスワードの誤りの理由。無ければ空。 */
    public Optional<String> check(String password) {
        if (password == null || password.isEmpty()) {
            return Optional.of(FieldError.REQUIRED);
        }
        if (password.codePointCount(0, password.length()) < minLength) {
            return Optional.of(FieldError.TOO_SHORT);
        }
        if (tooLong(password)) {
            return Optional.of(FieldError.TOO_LONG);
        }
        if (common.contains(password.toLowerCase(Locale.ROOT))) {
            return Optional.of(FieldError.TOO_COMMON);
        }
        return Optional.empty();
    }

    /** 新しいパスワードと、その確認を確かめる。誤りは errors に足す。 */
    public void check(String field, String password, String confirmation, List<FieldError> errors) {
        check(password).ifPresent(reason -> errors.add(new FieldError(field, reason)));
        if (confirmation == null || confirmation.isEmpty()) {
            errors.add(new FieldError(field + "Confirmation", FieldError.REQUIRED));
        } else if (!confirmation.equals(password)) {
            errors.add(new FieldError(field + "Confirmation", FieldError.MISMATCH));
        }
    }

    public String hash(String password) {
        return encoder.encode(password);
    }

    /** 照合する。{@code hash} が null（利用者がいない）でも、同じ程度の時間をかける。 */
    public boolean matches(String password, String hash) {
        boolean usable = password != null && !tooLong(password);
        boolean matched = encoder.matches(usable ? password : "", hash == null ? dummyHash : hash);
        return matched && usable && hash != null;
    }

    private static boolean tooLong(String password) {
        return password.getBytes(StandardCharsets.UTF_8).length > MAX_BYTES;
    }
}
