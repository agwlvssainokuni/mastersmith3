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
import { defineConfig, devices } from '@playwright/test'

/** 手元で2組に分けて同時に流すときは、組ごとに 0・10・20… を渡して、ポートとコンテナを分ける */
const OFFSET = Number(process.env['E2E_OFFSET'] ?? 0)
const PORT = 18083 + OFFSET
const TARGET_PORT = 19093 + OFFSET
const READY_PORT = 19094 + OFFSET
const chrome = { ...devices['Desktop Chrome'], viewport: { width: 1280, height: 800 } }

/** ビルドした WAR と、対象DB の見本（PostgreSQL のコンテナ）を起動して確かめる。`./gradlew e2eTest` で流す。 */
export default defineConfig({
  testDir: 'e2e',
  // DSL とロールはアプリに1組しか無いため、順に流す
  workers: 1,
  timeout: 120_000,
  expect: { timeout: 15_000 },
  forbidOnly: process.env['CI'] !== undefined,
  reporter: [['list'], ['html', { open: 'never' }]],
  use: {
    baseURL: `http://localhost:${PORT}`,
    // 見つからない要素を、テストの時間いっぱいまで待たない
    actionTimeout: 15_000,
    locale: 'ja-JP',
    timezoneId: 'Asia/Tokyo',
    trace: 'retain-on-failure',
    screenshot: 'only-on-failure',
  },
  projects: [
    // 何も用意していないところから始めるものを、先に流す
    { name: 'first', testMatch: 'first.spec.ts', use: chrome },
    { name: 'rest', testIgnore: 'first.spec.ts', use: chrome, dependencies: ['first'] },
  ],
  webServer: [
    {
      command: 'node e2e/target-db.mjs',
      url: `http://127.0.0.1:${READY_PORT}`,
      timeout: 180_000,
      // コンテナを片付けてから終える
      gracefulShutdown: { signal: 'SIGTERM', timeout: 20_000 },
      env: { TARGET_PORT: String(TARGET_PORT), READY_PORT: String(READY_PORT) },
    },
    {
      command: `java -jar "${process.env['MS_WAR']}"`,
      url: `http://localhost:${PORT}/actuator/health`,
      timeout: 180_000,
      env: {
        SERVER_PORT: String(PORT),
        MS_BASE_URL: `http://localhost:${PORT}`,
        MS_DB_URL: 'jdbc:h2:mem:e2e;DB_CLOSE_DELAY=-1',
        // テスト専用の鍵。文字 0 を 32 個並べたもの
        MS_JWT_SECRET: Buffer.from('0'.repeat(32)).toString('base64'),
        // 受け取るのは e2e/smtp.ts
        MS_SMTP_HOST: '127.0.0.1',
        MS_SMTP_PORT: String(18026 + OFFSET),
        MS_MAIL_FROM: 'noreply@example.com',
        MS_AUTH_REQUESTS_PER_MINUTE: '1000',
        MS_INITIAL_ADMIN_EMAIL: 'admin@example.com',
        MS_INITIAL_ADMIN_PASSWORD: 'e2e-admin-passphrase',
        MS_TARGET_TYPE: 'postgresql',
        MS_TARGET_HOST: '127.0.0.1',
        MS_TARGET_PORT: String(TARGET_PORT),
        MS_TARGET_DATABASE: 'sample',
        MS_TARGET_SCHEMA: 'sales',
        MS_TARGET_USERNAME: 'reader',
        MS_TARGET_PASSWORD: 'reader',
        MS_TARGET_WRITE_USERNAME: 'writer',
        MS_TARGET_WRITE_PASSWORD: 'writer',
      },
    },
  ],
})
