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

import { readFile } from 'node:fs/promises'
import { expect, test } from '@playwright/test'
import { ADMIN, closeDialog, expectAccessible, login, prepare, resetPreferences, watchErrors } from './helpers'

test.beforeEach(async ({ request }) => {
  await resetPreferences(request)
  await prepare(request)
})

test('グループにロールを割り当て、YAML で書き出し、誤りを直して取り込み、切り替えて使う', async ({ page }) => {
  const errors = watchErrors(page)
  await page.goto('/admin/groups')
  await login(page)

  // グループを作り、自分を入れる
  await page.getByRole('button', { name: 'グループを作る' }).click()
  const dialog = page.getByRole('dialog')
  await dialog.getByLabel('名前').fill('営業部')
  await dialog.getByRole('button', { name: '保存する' }).click()
  const group = page.getByRole('row', { name: /営業部/ })
  await group.getByRole('button', { name: '利用者' }).click()
  await dialog.getByLabel('氏名かメールアドレスで絞り込む').fill('ADMIN')
  await dialog.getByLabel(new RegExp(ADMIN.email)).check()
  await dialog.getByRole('button', { name: '選んだ 1 人を入れる' }).click()
  await expect(dialog.getByRole('button', { name: '外す' })).toBeVisible()
  await closeDialog(dialog)
  await expect(group).toContainText('1 人')

  // ロールを作り、グループに割り当てる
  await page.getByRole('link', { name: 'ロール', exact: true }).click()
  await page.getByRole('button', { name: 'ロールを作る' }).click()
  await dialog.getByLabel('名前').fill('営業')
  await dialog.getByRole('button', { name: '保存する' }).click()
  const role = page.getByRole('row', { name: /^営業/ })
  await role.getByRole('button', { name: '割り当て' }).click()
  await dialog.getByLabel(/営業部/).check()
  await dialog.getByRole('button', { name: '選んだ 1 件に割り当てる' }).click()
  await expect(dialog.getByRole('button', { name: '外す' })).toBeVisible()
  await closeDialog(dialog)

  // 権限を付ける
  await role.getByRole('button', { name: '権限' }).click()
  await page.getByLabel('sales.orders の設定', { exact: true }).selectOption('READ')
  await expect(page.getByText('「sales.orders」の権限を保存しました。')).toBeVisible()
  await page.getByLabel('sales.orders の行の追加').selectOption('ALLOW')
  await expect(page.getByLabel('sales.orders の行の追加')).toHaveValue('ALLOW')

  // 書き出す
  const downloading = page.waitForEvent('download')
  await page.getByRole('button', { name: 'YAML 出力' }).click()
  const yaml = await readFile(await (await downloading).path(), 'utf8')
  expect(yaml).toContain('営業')

  // 誤りのあるファイルは、場所と理由を出して止める
  const choose = async (text: string) => {
    await dialog
      .getByLabel('ファイル')
      .setInputFiles({ name: 'roles.yaml', mimeType: 'application/yaml', buffer: Buffer.from(text) })
    await dialog.getByRole('button', { name: '調べる' }).click()
  }
  await page.getByRole('button', { name: 'YAML 取込' }).click()
  await choose(yaml.replaceAll('READ', 'WRITE'))
  await expect(dialog.getByText(/^ファイルに \d+ 件の誤りがあります。/)).toBeVisible()
  await expectAccessible(page)

  // 変わるところを見てから置き換える
  await choose(yaml.replace('orders:', 'customers:'))
  await expect(dialog.getByRole('row', { name: /増える/ })).toContainText('customers')
  await expectAccessible(page)
  await dialog.getByRole('button', { name: '置き換える' }).click()
  await expect(page.getByText('権限を置き換えました。')).toBeVisible()

  // 作業ロールを切り替えると、メニューが変わる
  await page.getByRole('link', { name: 'ホーム' }).click()
  await expect(page.getByRole('link', { name: '作業', exact: true })).toBeVisible()
  await page.getByRole('button', { name: /^作業ロール/ }).click()
  await page.getByRole('menuitem', { name: '営業' }).click()
  await expect(page.getByText('作業ロールを「営業」に変えました。')).toBeVisible()
  await expect(page.getByRole('link', { name: '作業', exact: true })).toHaveCount(0)
  await page.getByRole('link', { name: '顧客' }).click()
  await expect(page.getByRole('table', { name: '顧客 の行' }).getByText('山田商店')).toBeVisible()
  await expect(page.getByText(/権限が無いため/).first()).toBeVisible()

  // 自分の権限で、できることが分かる
  await page.getByRole('button', { name: `${ADMIN.email} のメニュー` }).click()
  await page.getByRole('menuitem', { name: '自分の権限' }).click()
  await expect(page.getByText('作業ロール「営業」でできることです。')).toBeVisible()
  await expect(page.getByRole('row', { name: /顧客/ })).toContainText('読む')
  await expectAccessible(page)

  // 割り当てのあるロールは消せない
  await page.getByRole('link', { name: 'ロール', exact: true }).click()
  await expect(role.getByRole('button', { name: '消す' })).toBeDisabled()
  expect(errors).toEqual([])
})
