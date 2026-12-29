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

// 対象DB の見本。PostgreSQL のコンテナに、開発用の見本（dev/sample）と E2E だけの表（seed.sql）を流す。
import { spawn, spawnSync } from 'node:child_process'
import { createServer } from 'node:http'
import { dirname, join } from 'node:path'
import { fileURLToPath } from 'node:url'

const NAME = `mastersmith3-e2e-target-${process.env.TARGET_PORT}`
const here = dirname(fileURLToPath(import.meta.url))
const mount = (path, name) => ['-v', `${join(here, path)}:/docker-entrypoint-initdb.d/${name}:ro`]
const remove = () => spawnSync('docker', ['rm', '-f', '-v', NAME])

// 前の回が途中で止まって残っていれば、片付ける
remove()
const server = spawn(
  'docker',
  [
    'run',
    '--rm',
    `--name=${NAME}`,
    `--publish=127.0.0.1:${process.env.TARGET_PORT}:5432`,
    '--env=POSTGRES_PASSWORD=root',
    '--env=POSTGRES_DB=sample',
    ...mount('../../dev/sample/postgresql.sql', '1-sample.sql'),
    ...mount('seed.sql', '2-seed.sql'),
    // compose.yaml と同じ版にそろえる
    'postgres:19.0',
  ],
  { stdio: ['ignore', 'ignore', 'inherit'] },
)
let stopping = false
for (const signal of ['SIGINT', 'SIGTERM']) {
  process.on(signal, () => {
    stopping = true
    remove()
    process.exit(0)
  })
}
server.on('exit', (code) => {
  if (!stopping) process.exit(code ?? 1)
})

// 見本を流している間は TCP では受け付けない。つながるようになったら、用意ができたことを知らせる
const ready = () =>
  spawnSync('docker', ['exec', NAME, 'pg_isready', '-q', '-h', '127.0.0.1', '-U', 'postgres']).status === 0
const timer = setInterval(() => {
  if (!ready()) return
  clearInterval(timer)
  createServer((_, response) => response.end('ready')).listen(Number(process.env.READY_PORT), '127.0.0.1')
}, 500)
