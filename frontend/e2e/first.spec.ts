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
import { ADMIN, closeDialog, expectAccessible, login, resetPreferences, watchErrors } from './helpers'

test.beforeEach(({ request }) => resetPreferences(request))

test('DSL を作って適用し、ロールに権限を付けると、行を見られる', async ({ page }) => {
  const errors = watchErrors(page)
  await page.goto('/')
  await expect(page).toHaveURL('/login')
  await expectAccessible(page)
  await login(page)
  await expect(page.getByText('使えるロールがありません')).toBeVisible()
  await expectAccessible(page)

  // 対象DB から DSL を作り、確かめて適用する
  await page.getByRole('link', { name: 'DSL', exact: true }).click()
  await expect(page.getByText('まだ適用していません。業務の画面は開けません。')).toBeVisible()
  await expectAccessible(page)
  await page.getByRole('button', { name: '対象DB から作る' }).click()
  await expect(page.getByText(/^テーブル 11・ビュー 2・列 \d+$/)).toBeVisible()
  await expect(page.getByText('sales.orders', { exact: true })).toBeVisible()
  await expectAccessible(page)
  await page.getByRole('button', { name: '適用する' }).click()
  await page.getByRole('alertdialog').getByRole('button', { name: '適用する' }).click()
  await expect(page.getByText('DSL を適用しました。')).toBeVisible()
  await expect(page.getByRole('table', { name: '履歴' })).toContainText('対象DB から作成')
  await expectAccessible(page)

  // ロールを作り、自分に割り当てる
  await page.getByRole('link', { name: 'ロール', exact: true }).click()
  await page.getByRole('button', { name: 'ロールを作る' }).click()
  const dialog = page.getByRole('dialog')
  await dialog.getByLabel('名前').fill('受注担当')
  await dialog.getByRole('button', { name: '保存する' }).click()
  const role = page.getByRole('row', { name: /受注担当/ })
  await role.getByRole('button', { name: '割り当て' }).click()
  await dialog.getByLabel(new RegExp(ADMIN.email)).check()
  await dialog.getByRole('button', { name: '選んだ 1 件に割り当てる' }).click()
  await expect(dialog.getByRole('button', { name: '外す' })).toBeVisible()
  await expectAccessible(page)
  await closeDialog(dialog)

  // ロールに権限を付ける
  await role.getByRole('button', { name: '権限' }).click()
  await expect(page).toHaveURL(/\/admin\/permissions\?role=\d+$/)
  await page.getByLabel('sales の設定', { exact: true }).selectOption('READ')
  await expect(page.getByText('スキーマ「sales」の設定')).toHaveCount(13)
  await page.getByRole('button', { name: 'sales.customers を開閉' }).click()
  await page.getByLabel('sales.customers.phone の設定').selectOption('NONE')
  await expect(page.getByRole('row', { name: /phone/ }).getByText('この行の設定')).toBeVisible()
  await expectAccessible(page)

  // メニューから行を見る。見せない列は出ない
  await page.getByRole('link', { name: 'ホーム' }).click()
  await expect(page.getByRole('button', { name: /^顧客/ })).toBeVisible()
  await expectAccessible(page)
  await page.getByRole('link', { name: '顧客' }).click()
  const customers = page.getByRole('table', { name: '顧客 の行' })
  await expect(customers.getByText('山田商店')).toBeVisible()
  await expect(customers.getByText('電話番号')).toHaveCount(0)
  await page.getByRole('link', { name: '注文', exact: true }).click()
  await expect(page).toHaveURL('/data/sales/orders')
  await expect(page.getByText('1–50 / 1,234 件')).toBeVisible()
  // ページ番号の欄が、隣のボタンに重なっていない
  const input = (await page.getByLabel('ページ', { exact: true }).boundingBox())!
  const next = (await page.getByRole('button', { name: '次へ' }).boundingBox())!
  expect(input.x + input.width).toBeLessThanOrEqual(next.x)
  // 画面の全体は横に広がらない。広がるのは表の中だけ
  expect(await page.evaluate(() => document.documentElement.scrollWidth <= window.innerWidth)).toBe(true)
  await expectAccessible(page)

  await page.getByRole('button', { name: /^金額/ }).click()
  await expect(page).toHaveURL(/\?sort=amount$/)
  await page.getByRole('button', { name: /^金額/ }).click()
  await expect(page).toHaveURL(/\?sort=amount&dir=desc$/)
  const top = page.getByRole('row').nth(1)
  await expect(top).toContainText('99,')
  const previous = (await top.textContent())!
  await page.getByRole('button', { name: '次へ' }).click()
  await expect(page.getByText('51–100 / 1,234 件')).toBeVisible()
  await expect(top).not.toHaveText(previous)

  // 再読み込みしても、ログインも表示も続く
  const row = (await top.textContent())!
  await page.reload()
  await expect(page.getByText('51–100 / 1,234 件')).toBeVisible()
  await expect(top).toHaveText(row)

  // 英語とダークテーマ
  await page.getByRole('button', { name: `${ADMIN.email} のメニュー` }).click()
  await page.getByRole('menuitem', { name: 'English' }).click()
  await expect(page.getByText('51–100 of 1,234')).toBeVisible()
  await page.getByRole('button', { name: `Menu of ${ADMIN.email}` }).click()
  await page.getByRole('menuitem', { name: 'Use the dark theme' }).click()
  await expect(page.locator('html')).toHaveAttribute('data-theme', 'dark')
  await expectAccessible(page)

  // ログアウトすると、戻っても見えない
  const url = page.url()
  await page.getByRole('button', { name: `Menu of ${ADMIN.email}` }).click()
  await page.getByRole('menuitem', { name: 'Sign out' }).click()
  await expect(page).toHaveURL('/login')
  await page.goto(url)
  await expect(page).toHaveURL(/\/login\?next=/)
  expect(errors).toEqual([])
})
