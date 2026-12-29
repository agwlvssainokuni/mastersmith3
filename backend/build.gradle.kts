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
import org.springframework.boot.gradle.plugin.SpringBootPlugin

plugins {
    java
    war
    alias(libs.plugins.spring.boot)
    alias(libs.plugins.spotless)
}

java {
    toolchain {
        languageVersion.set(JavaLanguageVersion.of(25))
    }
}

dependencyLocking {
    lockAllConfigurations()
}

dependencies {
    implementation(platform(SpringBootPlugin.BOM_COORDINATES))
    providedRuntime(platform(SpringBootPlugin.BOM_COORDINATES))
    testImplementation(platform(SpringBootPlugin.BOM_COORDINATES))

    implementation("org.springframework.boot:spring-boot-starter-webmvc")
    implementation("org.springframework.boot:spring-boot-starter-security")
    implementation("org.springframework.boot:spring-boot-starter-oauth2-resource-server")
    implementation("org.springframework.boot:spring-boot-starter-validation")
    implementation("org.springframework.boot:spring-boot-starter-data-jpa")
    implementation("org.springframework.boot:spring-boot-starter-flyway")
    implementation("org.springframework.boot:spring-boot-starter-cache")
    implementation("org.springframework.boot:spring-boot-starter-actuator")
    implementation("org.springframework.boot:spring-boot-starter-opentelemetry")
    implementation("com.github.ben-manes.caffeine:caffeine")
    implementation("org.springframework.boot:spring-boot-starter-mail")
    implementation("org.yaml:snakeyaml")
    implementation(libs.cherry.mustache)
    implementation(libs.json.schema.validator)
    implementation(libs.logstash.logback.encoder)

    // 内部DB は H2 と PostgreSQL、対象DB は3種類（各社の公式のドライバー）
    runtimeOnly("com.h2database:h2")
    runtimeOnly("org.postgresql:postgresql")
    // 誤りの文言と位置を、例外から取り出すため
    compileOnly("org.postgresql:postgresql")
    runtimeOnly("com.mysql:mysql-connector-j")
    runtimeOnly("org.mariadb.jdbc:mariadb-java-client")
    runtimeOnly("org.flywaydb:flyway-database-postgresql")

    // spring-boot-starter-tomcat を providedRuntime にすると spring-web まで外れるため、-runtime の方を使う
    providedRuntime("org.springframework.boot:spring-boot-starter-tomcat-runtime")

    testImplementation("org.springframework.boot:spring-boot-starter-webmvc-test")
    testImplementation("org.springframework.boot:spring-boot-starter-security-test")
    testImplementation("org.springframework.boot:spring-boot-testcontainers")
    testImplementation("org.testcontainers:testcontainers-junit-jupiter")
    testImplementation("org.testcontainers:testcontainers-postgresql")
    testImplementation("org.testcontainers:testcontainers-mysql")
    testImplementation("org.testcontainers:testcontainers-mariadb")
    testImplementation("com.h2database:h2")
    testImplementation(libs.greenmail)
    testImplementation(libs.jqwik)
    testImplementation(libs.archunit)
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
}

tasks.withType<JavaCompile>().configureEach {
    options.encoding = "UTF-8"
    options.compilerArgs.addAll(listOf("-parameters", "-Xlint:all,-processing,-serial,-classfile", "-Werror"))
}

// ---- 画面のビルド（npm） ----

// Gradle のデーモンは、別の場所（IDE など）から PATH の違うまま起動されていることがある。
// 名前だけを渡すとデーモンの PATH で探されるため、実行した側の PATH から場所を決める
val npm: String = System.getenv("PATH").orEmpty().split(File.pathSeparator)
    .map { File(it, "npm") }
    .firstOrNull { it.canExecute() }
    ?.path ?: "npm"

// npm が入れ終わりに書くファイル。node_modules の全体を出力にすると、何万個ものファイルを読んでしまう
val npmMarker = "node_modules/.package-lock.json"

val uiKitDir = rootProject.file("vendor/make-you-chic-ui")
val frontendDir = rootProject.file("frontend")

val uiKitInstall = tasks.register<Exec>("uiKitInstall") {
    group = "frontend"
    description = "make-you-chic-ui の依存を lockfile どおりに入れる"
    workingDir = uiKitDir
    commandLine(npm, "ci", "--ignore-scripts", "--no-audit", "--no-fund")
    inputs.file(uiKitDir.resolve("package-lock.json"))
    outputs.file(uiKitDir.resolve(npmMarker))
}

val uiKitBuild = tasks.register<Exec>("uiKitBuild") {
    group = "frontend"
    description = "make-you-chic-ui をビルドする"
    dependsOn(uiKitInstall)
    workingDir = uiKitDir
    commandLine(npm, "run", "build")
    inputs.dir(uiKitDir.resolve("packages/make-you-chic-ui/src"))
    inputs.file(uiKitDir.resolve("packages/make-you-chic-ui/package.json"))
    outputs.dir(uiKitDir.resolve("packages/make-you-chic-ui/dist"))
}

val frontendInstall = tasks.register<Exec>("frontendInstall") {
    group = "frontend"
    description = "画面の依存を lockfile どおりに入れる"
    dependsOn(uiKitBuild)
    workingDir = frontendDir
    commandLine(npm, "ci", "--no-audit", "--no-fund")
    inputs.file(frontendDir.resolve("package-lock.json"))
    outputs.file(frontendDir.resolve(npmMarker))
}

fun frontendTask(name: String, script: String, text: String) = tasks.register<Exec>(name) {
    group = "frontend"
    description = text
    dependsOn(frontendInstall)
    workingDir = frontendDir
    commandLine(npm, "run", script)
}

frontendTask("frontendFormatCheck", "format:check", "画面の書式を確かめる（Prettier）")
frontendTask("frontendLint", "lint", "画面の静的検査（oxlint・ESLint・Stylelint）")
frontendTask("frontendTest", "test", "画面の単体テスト（Vitest）")
val frontendBuild = frontendTask("frontendBuild", "build", "画面をビルドする（型の検査と Vite）")
frontendBuild {
    inputs.dir(frontendDir.resolve("src"))
    inputs.dir(frontendDir.resolve("public"))
    inputs.files(listOf("index.html", "package.json", "package-lock.json", "vite.config.ts", "tsconfig.json").map(frontendDir::resolve))
    inputs.dir(uiKitDir.resolve("packages/make-you-chic-ui/dist"))
    outputs.dir(frontendDir.resolve("dist"))
}

// ---- 成果物（PLT-003）。実行可能 WAR だけを作る ----

tasks.war {
    enabled = false
}

tasks.bootWar {
    dependsOn(frontendBuild)
    archiveBaseName.set("mastersmith")
    archiveClassifier.set("")
    into("WEB-INF/classes/static") {
        from(frontendDir.resolve("dist"))
    }
}

springBoot {
    // 時刻を入れると、中身が同じでも毎回 WAR を作り直すことになる
    buildInfo { excludes.set(setOf("time")) }
}

// 手元で動かすとき。設定はプロジェクトの直下の .env から読み、内部DB のファイルも直下の data/ に置く
tasks.bootRun {
    workingDir = rootProject.projectDir
    val envFile = rootProject.file(".env")
    if (envFile.exists()) {
        envFile.readLines()
            .filter { it.isNotBlank() && !it.startsWith("#") && "=" in it }
            .forEach { environment(it.substringBefore("="), it.substringAfter("=")) }
    }
}

// ---- テスト（PLT-041） ----

// コンテナを使うテストには @Tag("container") を付け、integrationTest だけで流す
val colimaSocket = file("${System.getProperty("user.home")}/.colima/default/docker.sock")

fun Test.common() {
    // 1つの JVM が 1GB ほど使うため、コアの数の半分、多くても4つまで
    maxParallelForks = (Runtime.getRuntime().availableProcessors() / 2).coerceIn(1, 4)
    // jqwik の作業のファイルをソースの場所に残さない
    systemProperty("jqwik.database", layout.buildDirectory.file("jqwik-database").get().asFile.absolutePath)
    // UTC で動く CI でも、タイムゾーンの取り違えに気づけるようにする
    systemProperty("user.timezone", "Asia/Tokyo")
    testLogging {
        exceptionFormat = org.gradle.api.tasks.testing.logging.TestExceptionFormat.FULL
    }
}

tasks.test {
    useJUnitPlatform { excludeTags("container") }
    common()
}

val integrationTest = tasks.register<Test>("integrationTest") {
    group = "verification"
    description = "コンテナの実際の DB を使うテスト"
    testClassesDirs = sourceSets.test.get().output.classesDirs
    classpath = sourceSets.test.get().runtimeClasspath
    useJUnitPlatform { includeTags("container") }
    common()
    if (System.getenv("DOCKER_HOST").isNullOrEmpty() && colimaSocket.exists()) {
        environment("DOCKER_HOST", "unix://${colimaSocket.absolutePath}")
        environment("TESTCONTAINERS_DOCKER_SOCKET_OVERRIDE", "/var/run/docker.sock")
    }
    shouldRunAfter(tasks.test)
}

val h2Jar = configurations.testRuntimeClasspath.map { classpath -> classpath.first { it.name.startsWith("h2-") } }

tasks.register<Exec>("e2eTest") {
    group = "verification"
    description = "WAR をブラウザで操作して確かめる（Playwright）。初めての1回は npx playwright install chromium が要る"
    dependsOn(tasks.bootWar)
    workingDir = frontendDir
    commandLine(npm, "run", "e2e")
    environment("MS_WAR", tasks.bootWar.get().archiveFile.get().asFile.absolutePath)
    doFirst { environment("H2_JAR", h2Jar.get().absolutePath) }
}

// ---- 書式とライセンスヘッダー ----

spotless {
    java {
        target("src/**/*.java")
        palantirJavaFormat(libs.versions.palantir.java.format.get())
        licenseHeaderFile(rootProject.file("config/license-header-java.txt"))
        removeUnusedImports()
    }
    kotlinGradle {
        target("*.gradle.kts", "../*.gradle.kts")
        licenseHeaderFile(rootProject.file("config/license-header-java.txt"), "(plugins|import|pluginManagement)")
    }
}
