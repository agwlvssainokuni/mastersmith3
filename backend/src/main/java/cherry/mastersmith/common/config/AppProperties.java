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
package cherry.mastersmith.common.config;

import java.time.Duration;
import java.util.Base64;
import java.util.List;
import java.util.Locale;
import java.util.stream.Stream;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.util.unit.DataSize;

/**
 * アプリの設定（PLT-010・PLT-011）。環境変数の名前との対応は application.yaml に書く。
 *
 * <p>値が正しくないときは起動を止める。例外の文言には環境変数の名前と直し方だけを入れ、値は入れない。
 */
@ConfigurationProperties("ms")
public record AppProperties(
        String baseUrl,
        Auth auth,
        Account account,
        Mail mail,
        Target target,
        Dsl dsl,
        Records records,
        Csv csv,
        Audit audit) {

    public AppProperties {
        require(baseUrl != null && baseUrl.matches("https?://[^\\s?#@]+"), "MS_BASE_URL は http か https の URL にしてください");
        baseUrl = baseUrl.replaceAll("/+$", "");
    }

    private static void require(boolean ok, String message) {
        if (!ok) {
            throw new IllegalArgumentException(message);
        }
    }

    private static boolean positive(Duration value) {
        return value != null && value.isPositive();
    }

    private static boolean minutes(Duration value) {
        return value != null && value.toMinutes() >= 1;
    }

    private static byte[] base64(String value, String name) {
        try {
            return Base64.getDecoder().decode(value.strip());
        } catch (IllegalArgumentException e) {
            // 元の例外の文言には値の一部が入ることがあるため、つながない
            throw new IllegalArgumentException(name + " は Base64 にしてください");
        }
    }

    public record Auth(
            String jwtSecret,
            Duration accessTokenTtl,
            Duration refreshTokenTtl,
            int passwordMinLength,
            int lockThreshold,
            Duration lockDuration,
            int requestsPerMinute,
            String initialAdminEmail,
            String initialAdminPassword) {

        public Auth {
            require(
                    jwtSecret != null && !jwtSecret.isBlank(),
                    "MS_JWT_SECRET を設定してください（32 バイト以上を Base64 にした値。例: openssl rand -base64 48）");
            require(base64(jwtSecret, "MS_JWT_SECRET").length >= 32, "MS_JWT_SECRET は 32 バイト以上にしてください");
            require(positive(accessTokenTtl), "MS_ACCESS_TOKEN_TTL は 0 より長くしてください");
            require(positive(refreshTokenTtl), "MS_REFRESH_TOKEN_TTL は 0 より長くしてください");
            require(passwordMinLength >= 8 && passwordMinLength <= 72, "MS_PASSWORD_MIN_LENGTH は 8〜72 にしてください");
            require(lockThreshold >= 1, "MS_LOGIN_LOCK_THRESHOLD は 1 以上にしてください");
            require(positive(lockDuration), "MS_LOGIN_LOCK_DURATION は 0 より長くしてください");
            require(requestsPerMinute >= 1, "MS_AUTH_REQUESTS_PER_MINUTE は 1 以上にしてください");
        }

        public byte[] jwtKey() {
            return base64(jwtSecret, "MS_JWT_SECRET");
        }

        @Override
        public String toString() {
            return "Auth[***]";
        }
    }

    public record Account(Duration invitationValidity, Duration passwordResetValidity) {

        public Account {
            require(minutes(invitationValidity), "MS_INVITATION_VALIDITY は 1 分以上にしてください");
            require(minutes(passwordResetValidity), "MS_PASSWORD_RESET_VALIDITY は 1 分以上にしてください");
        }
    }

    /** メールの送信。host が空なら送れない（招待と再設定の依頼は 503 になる）。 */
    public record Mail(
            String host,
            int port,
            String username,
            String password,
            boolean starttls,
            boolean ssl,
            String from,
            String fromName) {

        public Mail {
            if (host != null && !host.isBlank()) {
                require(port >= 1 && port <= 65535, "MS_SMTP_PORT は 1〜65535 にしてください");
                require(
                        from != null && from.matches("[^\\s@<>]+@[^\\s@<>]+"),
                        "MS_SMTP_HOST を設定したときは、MS_MAIL_FROM に差出人のメールアドレスを設定してください");
                require(!(starttls && ssl), "MS_SMTP_STARTTLS と MS_SMTP_SSL は、どちらか片方だけを true にしてください");
                require(
                        fromName != null && fromName.codePoints().noneMatch(Character::isISOControl),
                        "MS_MAIL_FROM_NAME に改行などの制御文字は使えません");
            }
        }

        public boolean configured() {
            return host != null && !host.isBlank();
        }

        @Override
        public String toString() {
            return "Mail[***]";
        }
    }

    /**
     * 対象DB（REC-050）。すべて空なら使わない。一部だけを書いたときは、書き忘れとみなして起動を止める。
     *
     * @param writeUsername 書き込みの利用者。空なら、業務データは読み取りだけになる
     * @param parameters ドライバーに渡すパラメータ（{@code 名前=値}）
     */
    public record Target(
            String type,
            String host,
            Integer port,
            String database,
            String schema,
            String username,
            String password,
            String writeUsername,
            String writePassword,
            List<String> parameters,
            Duration statementTimeout,
            int poolSize,
            int writePoolSize) {

        private static final List<String> TYPES = List.of("mysql", "mariadb", "postgresql");

        public Target {
            require(
                    statementTimeout != null && statementTimeout.toSeconds() >= 1,
                    "MS_TARGET_STATEMENT_TIMEOUT は 1 秒以上にしてください");
            require(poolSize >= 1, "MS_TARGET_POOL_SIZE は 1 以上にしてください");
            require(writePoolSize >= 1, "MS_TARGET_WRITE_POOL_SIZE は 1 以上にしてください");
            parameters = parameters == null
                    ? List.of()
                    : parameters.stream()
                            .map(String::strip)
                            .filter(item -> !item.isEmpty())
                            .toList();
            boolean any = Stream.of(type, host, database, schema, username, password, writeUsername, writePassword)
                            .anyMatch(Target::present)
                    || port != null
                    || !parameters.isEmpty();
            if (any) {
                type = present(type) ? type.strip().toLowerCase(Locale.ROOT) : "";
                require(TYPES.contains(type), "MS_TARGET_TYPE は mysql・mariadb・postgresql のどれかにしてください");
                require(present(host) && !host.matches(".*[\\s/?#@].*"), "MS_TARGET_HOST に対象DB のホスト名を設定してください");
                require(port == null || (port >= 1 && port <= 65535), "MS_TARGET_PORT は 1〜65535 にしてください");
                require(
                        present(database) && !database.matches(".*[/?#&;\\\\].*"),
                        "MS_TARGET_DATABASE に対象DB のデータベースの名前を設定してください");
                require(present(username), "MS_TARGET_USERNAME に対象DB の読み取りの利用者を設定してください");
                require(
                        present(writeUsername) || !present(writePassword),
                        "MS_TARGET_WRITE_PASSWORD を設定したときは、MS_TARGET_WRITE_USERNAME も設定してください");
                require(
                        parameters.stream().allMatch(item -> item.matches("[A-Za-z][A-Za-z0-9_.]*=[^&;?]*")),
                        "MS_TARGET_PARAMETERS は「名前=値」をコンマでつないだ形にしてください");
                boolean postgresql = type.equals("postgresql");
                if (port == null) {
                    port = postgresql ? 5432 : 3306;
                }
                if (!present(schema)) {
                    schema = postgresql ? "public" : database;
                }
                require(
                        postgresql || schema.equals(database),
                        "MySQL と MariaDB では、MS_TARGET_SCHEMA を MS_TARGET_DATABASE と同じにするか、空にしてください");
            }
        }

        private static boolean present(String value) {
            return value != null && !value.isBlank();
        }

        public boolean configured() {
            return present(host);
        }

        public boolean writable() {
            return present(writeUsername);
        }

        @Override
        public String toString() {
            return "Target[***]";
        }
    }

    /**
     * DSL（DSL-010・DSL-030）。
     *
     * @param historyLimit 残す適用の履歴の数
     */
    public record Dsl(DataSize maxSize, int historyLimit) {

        public Dsl {
            require(
                    maxSize != null && maxSize.toKilobytes() >= 1 && maxSize.compareTo(DataSize.ofMegabytes(10)) <= 0,
                    "MS_DSL_MAX_SIZE は 1KB〜10MB にしてください");
            require(historyLimit >= 1 && historyLimit <= 1_000, "MS_DSL_HISTORY_LIMIT は 1〜1000 にしてください");
        }
    }

    /** @param maxChanges 1回で反映できる変更の数 */
    public record Records(int maxChanges) {

        public Records {
            require(maxChanges >= 1 && maxChanges <= 10_000, "MS_RECORDS_MAX_CHANGES は 1〜10000 にしてください");
        }
    }

    /**
     * CSV の出力と取込（REC-040・REC-041）。
     *
     * @param maxExportRows 出力できる行の数。取り込む CSV の行の数の上限も兼ねる
     */
    public record Csv(int maxExportRows, DataSize maxImportSize) {

        public Csv {
            require(maxExportRows >= 1 && maxExportRows <= 10_000_000, "MS_CSV_MAX_EXPORT_ROWS は 1〜10000000 にしてください");
            require(
                    maxImportSize != null
                            && maxImportSize.toKilobytes() >= 1
                            && maxImportSize.compareTo(DataSize.ofMegabytes(100)) <= 0,
                    "MS_CSV_MAX_IMPORT_SIZE は 1KB〜100MB にしてください");
        }
    }

    public record Audit(int bulkAccessThreshold) {

        public Audit {
            require(bulkAccessThreshold >= 1, "MS_BULK_ACCESS_THRESHOLD は 1 以上にしてください");
        }
    }
}
