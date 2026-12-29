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
import { createServer, type Server, type Socket } from 'node:net'

export interface Mail {
  to: string
  text: string
}

/** 受け取るだけの SMTP サーバー。招待のメールを読むために使う。 */
export class SmtpSink {
  readonly mails: Mail[] = []
  private readonly server: Server = createServer((socket) => this.serve(socket))

  listen(port: number): Promise<void> {
    return new Promise((resolve) => this.server.listen(port, '127.0.0.1', resolve))
  }

  close(): void {
    this.server.close()
  }

  private serve(socket: Socket): void {
    let buffer = ''
    let data = false
    let to = ''
    const reply = (line: string) => socket.write(`${line}\r\n`)
    reply('220 sink')
    socket.setEncoding('latin1')
    socket.on('error', () => socket.destroy())
    socket.on('data', (chunk: string) => {
      buffer += chunk
      for (;;) {
        const end = buffer.indexOf(data ? '\r\n.\r\n' : '\r\n')
        if (end < 0) return
        const part = buffer.slice(0, end)
        buffer = buffer.slice(end + (data ? 5 : 2))
        if (data) {
          this.mails.push({ to, text: plainText(part) })
          data = false
          reply('250 OK')
          continue
        }
        const command = part.slice(0, 4).toUpperCase()
        if (command === 'RCPT') to = /<(.+)>/.exec(part)?.[1] ?? ''
        data = command === 'DATA'
        reply(data ? '354 go' : command === 'QUIT' ? '221 bye' : '250 OK')
        if (command === 'QUIT') socket.end()
      }
    })
  }
}

/** 文字だけの本文を取り出す。 */
function plainText(message: string): string {
  const match = /Content-Type: text\/plain[^]*?\r\nContent-Transfer-Encoding: (\S+)\r\n\r\n([^]*?)\r\n--/.exec(message)
  if (!match) return ''
  const [, encoding = '', body = ''] = match
  const bytes =
    encoding.toLowerCase() === 'base64'
      ? Buffer.from(body, 'base64')
      : Buffer.from(
          body
            .replaceAll(/=\r\n/g, '')
            .replaceAll(/=([0-9A-F]{2})/g, (_, hex: string) => String.fromCodePoint(Number.parseInt(hex, 16))),
          'latin1',
        )
  return bytes.toString('utf8')
}
