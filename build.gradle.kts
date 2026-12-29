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

plugins {
    alias(libs.plugins.spring.boot) apply false
    alias(libs.plugins.spotless) apply false
}

// ---- 検査の入口（PLT-042） ----

fun run(vararg command: String): String {
    val process = ProcessBuilder(*command).directory(rootDir).redirectErrorStream(true).start()
    val out = process.inputStream.bufferedReader().readText()
    if (process.waitFor() != 0) {
        throw GradleException("${command.joinToString(" ")} が失敗しました:\n$out")
    }
    return out
}

val verifyLicense = tasks.register("verifyLicense") {
    group = "verification"
    description = "画面のファイルのライセンスヘッダーを確かめる（Java と Gradle は Spotless が見る）"
    val targets = fileTree("frontend") {
        include("*.html", "*.ts", "*.js", "src/**", "scripts/**", "e2e/**", "public/**/*.js")
        exclude("node_modules/**", "dist/**")
    }
    val base = rootDir
    inputs.files(targets)
    doLast {
        val extensions = setOf("ts", "tsx", "js", "mjs", "css", "html")
        val missing = targets.files
            .filter { it.extension in extensions }
            .filter { file -> file.useLines { lines -> lines.take(20).none { "Licensed under the Apache License, Version 2.0" in it } } }
        if (missing.isNotEmpty()) {
            throw GradleException("ライセンスヘッダーが無いファイル:\n" + missing.joinToString("\n") { it.relativeTo(base).path })
        }
    }
}

val verifySecurity = tasks.register("verifySecurity") {
    group = "verification"
    description = "秘密情報（Gitleaks）と、依存の脆弱性（OSV-Scanner）を調べる"
    doLast {
        run("gitleaks", "git", "--no-banner", "--redact", "-c", ".gitleaks.toml", ".")
        run("osv-scanner", "scan", "--lockfile", "backend/gradle.lockfile", "--lockfile", "frontend/package-lock.json")
    }
}

val quick = listOf(
    ":backend:spotlessCheck", ":backend:frontendFormatCheck", ":backend:frontendLint", ":backend:test",
    ":backend:frontendTest", ":backend:bootWar",
)

tasks.register("verifyQuick") {
    group = "verification"
    description = "速い確かめ（コンテナを使うテストを除く）"
    dependsOn(verifyLicense, verifySecurity)
    dependsOn(quick)
}

tasks.register("verify") {
    group = "verification"
    description = "統合の前の全件の検査（E2E を除く）"
    dependsOn(verifyLicense, verifySecurity)
    dependsOn(quick)
    dependsOn(":backend:integrationTest")
}

tasks.register("e2eTest") {
    group = "verification"
    description = "WAR をブラウザで操作して確かめる（Playwright）"
    dependsOn(":backend:e2eTest")
}
