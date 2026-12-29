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

const PORT = 18080
const TARGET_PORT = 19092

/** ビルドした WAR と、対象DB の見本（H2 のサーバー）を起動して確かめる。`./gradlew :backend:e2eTest` で流す。 */
export default defineConfig({
  testDir: 'e2e',
  // 1つの流れの中で、接続や権限を順に作る
  workers: 1,
  timeout: 180_000,
  expect: { timeout: 15_000 },
  forbidOnly: process.env['CI'] !== undefined,
  reporter: [['list'], ['html', { open: 'never' }]],
  use: {
    baseURL: `http://localhost:${PORT}`,
    locale: 'ja-JP',
    timezoneId: 'Asia/Tokyo',
    viewport: { width: 1280, height: 800 },
    trace: 'retain-on-failure',
    screenshot: 'only-on-failure',
  },
  projects: [{ name: 'chromium', use: { ...devices['Desktop Chrome'], viewport: { width: 1280, height: 800 } } }],
  webServer: [
    { command: 'node e2e/target-db.mjs', port: TARGET_PORT, env: { TARGET_PORT: String(TARGET_PORT) } },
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
        MS_CREDENTIAL_KEYS: `1:${Buffer.from('0'.repeat(32)).toString('base64')}`,
        // 受け取るのは e2e/smtp.ts
        MS_SMTP_HOST: '127.0.0.1',
        MS_SMTP_PORT: '18025',
        MS_MAIL_FROM: 'noreply@example.com',
        MS_AUTH_REQUESTS_PER_MINUTE: '1000',
        MS_INITIAL_ADMIN_EMAIL: 'admin@example.com',
        MS_INITIAL_ADMIN_PASSWORD: 'e2e-admin-passphrase',
      },
    },
  ],
})
