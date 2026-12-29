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
import react from '@vitejs/plugin-react'
import { defineConfig } from 'vitest/config'

export default defineConfig({
  plugins: [react()],
  resolve: {
    // file: で取り込んだ make-you-chic-ui が別の React を読まないようにする
    dedupe: ['react', 'react-dom'],
  },
  server: {
    port: 5173,
    // 画面だけを開発サーバーで動かすときの、API の転送先
    proxy: {
      '/api': { target: process.env['MS_API'] ?? 'http://localhost:8080' },
      '/dsl/': { target: process.env['MS_API'] ?? 'http://localhost:8080' },
    },
  },
  build: {
    // フォントを CSS に埋め込まない（CSP と、キャッシュの効きのため）
    assetsInlineLimit: 0,
  },
  test: {
    environment: 'jsdom',
    // ファイルごとに jsdom を作り直すと、混んだマシンではワーカーの起動が時間切れになる。1つを使い回す
    // （ファイルの間で状態を持ち越さないよう、src/test/setup.ts で毎回片付ける）
    pool: 'threads',
    maxWorkers: 1,
    isolate: false,
    testTimeout: 20_000,
    include: ['src/**/*.test.{ts,tsx}'],
    setupFiles: ['src/test/setup.ts'],
    restoreMocks: true,
    unstubGlobals: true,
  },
})
