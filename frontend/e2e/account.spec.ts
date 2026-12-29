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
import { expect, test } from '@playwright/test'
import { ADMIN, expectAccessible, login, resetPreferences, watchErrors } from './helpers'
import { SmtpSink } from './smtp'

const sink = new SmtpSink()
test.beforeAll(() => sink.listen(18026 + Number(process.env['E2E_OFFSET'] ?? 0)))
test.afterAll(() => sink.close())

const PASSWORD = 'a passphrase for jiro'

/** 届いたメールのリンクを、アプリの中の道にして返す */
async function linkTo(address: string, count: number): Promise<string> {
  const received = () => sink.mails.filter((mail) => mail.to === address)
  await expect.poll(() => received().length).toBe(count)
  const link = /https?:\/\/\S+/.exec(received().at(-1)?.text ?? '')?.[0] ?? ''
  const url = new URL(link)
  return url.pathname + url.hash
}

test.beforeEach(({ request }) => resetPreferences(request))

test('招待した人が登録し、設定を変え、止められると使えなくなる', async ({ page, browser }) => {
  const errors = watchErrors(page)
  await page.goto('/')
  await login(page)

  // 招待する
  await page.getByRole('link', { name: '招待', exact: true }).click()
  await page.getByRole('button', { name: '招待する' }).click()
  const dialog = page.getByRole('dialog')
  await dialog.getByLabel('メールアドレス').fill(ADMIN.email)
  await dialog.getByRole('button', { name: '招待する' }).click()
  await expect(dialog.getByText('このメールアドレスの利用者は、すでにいます。')).toBeVisible()
  await expectAccessible(page)
  await dialog.getByLabel('メールアドレス').fill('jiro@example.com')
  await dialog.getByRole('button', { name: '招待する' }).click()
  await expect(page.getByRole('row', { name: /jiro@example\.com/ })).toContainText('送信済み')
  await expectAccessible(page)

  // 別の人の端末で、メールのリンクから登録する
  const other = await browser.newContext({ locale: 'ja-JP', timezoneId: 'Asia/Tokyo' })
  const jiro = await other.newPage()
  await jiro.goto(await linkTo('jiro@example.com', 1))
  await expect(jiro).toHaveURL('/register')
  await jiro.getByLabel('氏名').fill('鈴木 次郎')
  await jiro.getByLabel('パスワード', { exact: false }).first().fill('password1234')
  await jiro.getByLabel('パスワードの確認').fill('password1234')
  await jiro.getByRole('button', { name: '登録する' }).click()
  await expect(jiro.getByText('よく使われるパスワードは使えません。')).toBeVisible()
  await expectAccessible(jiro)
  await jiro.getByLabel('パスワード', { exact: false }).first().fill(PASSWORD)
  await jiro.getByLabel('パスワードの確認').fill(PASSWORD)
  await jiro.getByRole('button', { name: '登録する' }).click()
  await expect(jiro.getByText('登録が終わりました。')).toBeVisible()
  await expect(jiro.getByLabel('メールアドレス')).toHaveValue('jiro@example.com')
  await jiro.getByLabel('パスワード').fill(PASSWORD)
  await jiro.getByRole('button', { name: 'ログイン' }).click()
  await expect(jiro.getByText('管理者に、ロールを割り当ててもらってください。')).toBeVisible()

  // 自分の設定を変える
  await jiro.getByRole('button', { name: '鈴木 次郎 のメニュー' }).click()
  await jiro.getByRole('menuitem', { name: '設定' }).click()
  await jiro.getByLabel('言語').selectOption('en')
  await jiro.getByLabel('テーマ').selectOption('dark')
  await jiro.getByLabel('文字の大きさ').selectOption('lg')
  await jiro.getByRole('button', { name: '保存する' }).click()
  await expect(jiro.getByRole('heading', { name: 'Preferences' })).toBeVisible()
  await expect(jiro.locator('html')).toHaveAttribute('data-font-size', 'lg')
  await expectAccessible(jiro)
  await jiro.reload()
  await expect(jiro.getByRole('heading', { name: 'Preferences' })).toBeVisible()
  await expect(jiro.locator('html')).toHaveAttribute('data-theme', 'dark')

  // パスワードを変えても、この端末のログインは続く
  await jiro.getByRole('button', { name: 'Menu of 鈴木 次郎' }).click()
  await jiro.getByRole('menuitem', { name: 'Change password' }).click()
  await jiro.getByLabel('Current password').fill(PASSWORD)
  await jiro.getByLabel('New password').fill(`${PASSWORD} 2`)
  await jiro.getByLabel('Confirm the password').fill(`${PASSWORD} 2`)
  await jiro.getByRole('button', { name: 'Change the password' }).click()
  await expect(jiro.getByText('Your password has been changed.')).toBeVisible()
  await jiro.reload()
  await expect(jiro.getByRole('heading', { name: 'Change password' })).toBeVisible()

  // 管理者が止めると、次の操作でログインの画面へ移る
  await page.getByRole('link', { name: '利用者', exact: true }).click()
  await page.getByLabel('氏名かメールアドレス').fill('JIRO')
  await page.getByRole('button', { name: '探す' }).click()
  await expect(page.getByRole('row')).toHaveCount(2)
  await page.getByRole('button', { name: '鈴木 次郎 の操作' }).click()
  await page.getByRole('menuitem', { name: '止める' }).click()
  await page.getByRole('alertdialog').getByRole('button', { name: '止める' }).click()
  await expect(page.getByRole('row', { name: /次郎/ })).toContainText('停止中')
  await expectAccessible(page)
  await jiro.getByRole('link', { name: 'Home' }).click()
  await expect(jiro).toHaveURL(/\/login/)

  // 自分自身は止められない
  await page.getByLabel('氏名かメールアドレス').fill('admin')
  await page.getByRole('button', { name: '探す' }).click()
  await page.getByRole('button', { name: `${ADMIN.email} の操作` }).click()
  await expect(page.getByRole('menuitem', { name: '止める' })).toHaveAttribute('aria-disabled', 'true')
  expect(errors).toEqual([])
  await other.close()
})

test('パスワードを忘れても、メールのリンクから決め直せる', async ({ page, browser }) => {
  await page.goto('/')
  await login(page)
  await page.getByRole('link', { name: '招待', exact: true }).click()
  await page.getByRole('button', { name: '招待する' }).click()
  await page.getByRole('dialog').getByLabel('メールアドレス').fill('saburo@example.com')
  await page.getByRole('dialog').getByRole('button', { name: '招待する' }).click()
  const registration = await linkTo('saburo@example.com', 1)
  await page.getByRole('button', { name: `${ADMIN.email} のメニュー` }).click()
  await page.getByRole('menuitem', { name: 'ログアウト' }).click()
  await expect(page).toHaveURL('/login')
  await page.goto(registration)
  await page.getByLabel('氏名').fill('三郎')
  await page.getByLabel('パスワード', { exact: false }).first().fill(PASSWORD)
  await page.getByLabel('パスワードの確認').fill(PASSWORD)
  await page.getByRole('button', { name: '登録する' }).click()
  await expect(page.getByText('登録が終わりました。')).toBeVisible()

  // 別の端末では、ログインしたままにしておく
  const before = await browser.newContext()
  const other = await before.newPage()
  await other.goto('/login')
  await login(other, { email: 'saburo@example.com', password: PASSWORD })
  await expect(other.getByRole('heading', { name: 'ホーム' })).toBeVisible()

  await page.getByRole('link', { name: 'パスワードを忘れたとき' }).click()
  // URL は描き直しより先に変わるため、新しい画面の見出しを待つ
  await expect(page.getByRole('heading', { name: 'パスワードの再設定' })).toBeVisible()
  await page.getByLabel('メールアドレス').fill('saburo@example.com')
  await page.getByRole('button', { name: 'リンクを送る' }).click()
  await expect(page.getByText('再設定のリンクを送りました')).toBeVisible()
  await expectAccessible(page)

  const reset = await linkTo('saburo@example.com', 2)
  await page.goto(reset)
  await page.getByLabel('パスワード', { exact: false }).first().fill('a brand new passphrase')
  await page.getByLabel('パスワードの確認').fill('a brand new passphrase')
  await page.getByRole('button', { name: 'パスワードを変える' }).click()
  await expect(page.getByText('新しいパスワードでログインしてください。')).toBeVisible()
  await other.getByRole('button', { name: '三郎 のメニュー' }).click()
  await other.getByRole('menuitem', { name: 'ダークテーマにする' }).click()
  await expect(other).toHaveURL(/\/login/)
  await before.close()
  await login(page, { email: 'saburo@example.com', password: 'a brand new passphrase' })
  await expect(page.getByRole('heading', { name: 'ホーム' })).toBeVisible()

  // 使ったリンクは、もう使えない
  await page.goto('about:blank')
  await page.goto(reset)
  await expect(page.getByText('このリンクは使えません')).toBeVisible()
})

test('読み終わる前に何度も読み込み直しても、ログインしたまま（AUT-013）', async ({ page }) => {
  await page.goto('/')
  await login(page)
  await expect(page.getByRole('heading', { name: 'ホーム' })).toBeVisible()
  for (let i = 0; i < 30; i++) {
    // 更新の要求の、いろいろな途中で読み込み直す
    // oxlint-disable-next-line no-await-in-loop
    await page.reload({ waitUntil: 'commit' })
    // oxlint-disable-next-line no-await-in-loop
    await page.waitForTimeout(i * 8)
  }
  await expect(page.getByRole('heading', { name: 'ホーム' })).toBeVisible()
})

test('2つのタブで同時に開き直しても、どちらもログインしたまま（AUT-013）', async ({ page, context }) => {
  await page.goto('/')
  await login(page)
  await expect(page.getByRole('heading', { name: 'ホーム' })).toBeVisible()
  const second = await context.newPage()
  await second.goto('/')
  for (let i = 0; i < 5; i++) {
    // oxlint-disable-next-line no-await-in-loop
    await Promise.all([page.reload(), second.reload()])
    // oxlint-disable-next-line no-await-in-loop
    await expect(page.getByRole('heading', { name: 'ホーム' })).toBeVisible()
    // oxlint-disable-next-line no-await-in-loop
    await expect(second.getByRole('heading', { name: 'ホーム' })).toBeVisible()
  }
})
