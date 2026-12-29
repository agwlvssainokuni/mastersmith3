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

import { expect, test, type Locator, type Page } from '@playwright/test'
import { ADMIN, apply, closeDialog, expectAccessible, login, prepare, resetPreferences, watchErrors } from './helpers'

test.beforeEach(async ({ request }) => {
  await resetPreferences(request)
  await prepare(request)
})

const grid = (page: Page) => page.getByRole('table', { name: '作業 の行' })
/** 題名で行を探す。題名は、変えていないものを使う */
const row = (page: Page, title: string) =>
  grid(page)
    .getByRole('row')
    .filter({ has: page.getByText(title, { exact: true }) })

async function editCell(page: Page, title: string, column: string, value: string) {
  await row(page, title)
    .getByRole('button', { name: `${column}を編集` })
    .click()
  await grid(page).getByRole('textbox', { name: column }).fill(value)
  await page.keyboard.press('Enter')
}

test('絞り込み、まとめて編集し、誤りと同時編集を直して反映する', async ({ page, browser }) => {
  const errors = watchErrors(page)
  await page.goto('/')
  await login(page)
  await page.getByRole('link', { name: '作業', exact: true }).click()
  await expect(page.getByText('1–50 / 60 件')).toBeVisible()
  const search = page.getByRole('form', { name: '検索' })
  const dialog = page.getByRole('dialog')

  // DSL で決めた検索の欄と、足した条件で絞り込む
  await search.getByRole('checkbox', { name: '完了' }).check()
  await search.getByLabel('pointsの下限').fill('31')
  await search.getByRole('button', { name: '＋ 条件を足す' }).click()
  await search.getByLabel('列', { exact: true }).selectOption('題名')
  await search.getByLabel('比べ方').selectOption('で終わる')
  await search.getByLabel('値', { exact: true }).fill('3')
  await search.getByRole('button', { name: '検索する' }).click()
  await expect(page.getByText('1–1 / 1 件')).toBeVisible()
  await expect(row(page, '作業33')).toBeVisible()
  await expectAccessible(page)
  await page.reload()
  await expect(page.getByText('1–1 / 1 件')).toBeVisible()
  await page.getByRole('button', { name: '「題名」の条件を外す' }).click()
  await expect(page.getByText('1–10 / 10 件')).toBeVisible()
  await search.getByRole('button', { name: '消す', exact: true }).click()
  await search.getByRole('button', { name: '検索する' }).click()
  await expect(page.getByText('1–50 / 60 件')).toBeVisible()

  // いろいろな型のセルを変える
  await editCell(page, '作業2', 'points', '200')
  await row(page, '作業2').getByRole('button', { name: '状態を編集' }).click()
  await grid(page).getByRole('combobox', { name: '状態' }).selectOption('完了')
  await row(page, '作業2').getByRole('button', { name: 'doneを編集' }).click()
  await row(page, '作業2').getByRole('button', { name: 'dueを編集' }).click()
  await grid(page).getByLabel('due', { exact: true }).fill('2027-01-31')
  await page.keyboard.press('Enter')
  await row(page, '作業2').getByRole('button', { name: 'started_atを編集' }).click()
  await grid(page).getByLabel('started_at', { exact: true }).fill('2027-01-31T08:00:00')
  await page.keyboard.press('Enter')
  await expect(row(page, '作業2')).toContainText('2027-01-31 08:00:00')
  await editCell(page, '作業2', 'ticket', '0B0C0D0E-0000-4000-8000-0000000000FF')
  // 値を出さない列は、入れ替えだけができる
  await expect(page.getByText('secret-pin')).toHaveCount(0)
  await row(page, '作業2').getByRole('button', { name: 'pinを編集' }).click()
  await grid(page).getByLabel('pin', { exact: true }).fill('4649')
  await page.keyboard.press('Enter')
  await expect(row(page, '作業2')).toContainText('（新しい値）')
  // 参照の列は、選択肢から選ぶ。多いので、検索する形になる
  await row(page, '作業2').getByRole('button', { name: 'owner_codeを編集' }).click()
  await grid(page).getByRole('button', { name: 'owner_codeを選ぶ' }).click()
  await dialog.getByLabel('名前').fill('鈴木')
  await dialog.getByRole('button', { name: '検索する' }).click()
  await dialog.getByRole('button', { name: 'C002 を選ぶ' }).click()

  // 行を消す・足す
  await row(page, '作業3').getByRole('button', { name: '削除' }).click()
  await page.getByRole('button', { name: '行を追加' }).click()
  await expect(dialog.getByText('必ず入れる').first()).toBeVisible()
  await dialog.getByLabel('body').fill('窓から足した')
  await expectAccessible(page)
  await dialog.getByRole('button', { name: '未反映の変更に入れる' }).click()
  // 別のページの行も一緒に
  await page.getByRole('button', { name: '次へ' }).click()
  await editCell(page, '作業55', 'points', '1')
  await expect(page.getByText('未反映: 追加 1・変更 2・削除 1')).toBeVisible()
  await expectAccessible(page)

  // 誤りは、DSL で決めた文言でセルに出る
  await apply(page)
  await expect(page.getByText('2 行に誤りがあり、反映できませんでした')).toBeVisible()
  await expect(grid(page).getByText('入力してください。')).toBeAttached()
  await page.getByRole('button', { name: '一覧を見る' }).click()
  await expect(dialog.getByText('points: 100 以下で入れてください')).toBeVisible()
  await expectAccessible(page)
  await closeDialog(dialog)

  // 直して反映する。題名が重なると、対象DB が断る
  await page.getByRole('button', { name: '前へ' }).click()
  await editCell(page, '作業2', 'points', '20')
  const added = grid(page).getByRole('row').nth(1)
  await added.getByRole('button', { name: '題名を編集' }).click()
  await grid(page).getByRole('textbox', { name: '題名' }).fill('作業4')
  await page.keyboard.press('Enter')
  await apply(page)
  await expect(page.getByText('1 行に誤りがあり、反映できませんでした')).toBeVisible()
  await expect(added.getByText('同じものがすでにあります。')).toBeAttached()
  await added.getByRole('button', { name: '題名を編集' }).click()
  await grid(page).getByRole('textbox', { name: '題名' }).fill('新しい作業')
  await page.keyboard.press('Enter')

  // その間に、別の人が同じ行を変える
  const other = await browser.newContext({ locale: 'ja-JP', timezoneId: 'Asia/Tokyo' })
  const second = await other.newPage()
  await second.goto('/data/sales/tasks')
  await login(second)
  await row(second, '作業2').getByRole('button', { name: '詳細' }).click()
  await second.getByRole('dialog').getByLabel('body').fill('別の人が書いた\n2行目')
  await second.getByRole('dialog').getByRole('button', { name: 'この行だけ保存する' }).click()
  await expect(second.getByText('行を保存しました。')).toBeVisible()
  await other.close()

  await apply(page)
  const conflict = page.getByRole('alertdialog')
  await expect(conflict.getByText('ほかの人が先に変えています')).toBeVisible()
  await expect(conflict.getByRole('row', { name: /^body/ })).toContainText('別の人が書いた')
  await expect(conflict.getByRole('row', { name: /^points/ })).toContainText('20')
  await expect(conflict).not.toContainText('4649')
  await expectAccessible(page)
  await conflict.getByRole('button', { name: '今の値に自分の変更を重ねる' }).click()
  await apply(page)
  await expect(page.getByText('追加 1・変更 2・削除 1 を反映しました。')).toBeVisible()

  // 両方の変更が残っている
  const changed = row(page, '作業2')
  await expect(changed).toContainText('別の人が書いた')
  await expect(changed).toContainText('完了')
  await expect(changed).toContainText('はい')
  await expect(changed).toContainText('C002')
  await expect(changed).toContainText('2027-01-31 08:00:00')
  await expect(row(page, '作業3')).toHaveCount(0)
  await page.goto(`/data/sales/tasks?${new URLSearchParams({ f: '["title","IN","新しい作業","作業55"]' })}`)
  await expect(page.getByText('1–2 / 2 件')).toBeVisible()
  await expect(row(page, '新しい作業')).toContainText('未着手')

  // 長い文字は、詳細で全文を読んで直す
  await page.goto('/data/sales/tasks')
  await row(page, '作業1').getByRole('button', { name: 'bodyを編集' }).click()
  await expect(dialog.getByLabel('body')).toHaveValue('長い説明。'.repeat(300))
  await expect(dialog.getByText('山田商店')).toBeVisible()
  await expectAccessible(page)
  await dialog.getByLabel('body').fill('短い説明')
  await dialog.getByRole('button', { name: '未反映の変更に入れる' }).click()

  // 未反映のまま離れようとすると、確かめる
  await page.getByRole('link', { name: 'ホーム' }).click()
  const leave = page.getByRole('alertdialog')
  await expect(leave.getByText('未反映の変更があります')).toBeVisible()
  await leave.getByRole('button', { name: 'とどまる' }).click()
  await expect(row(page, '作業1')).toContainText('短い説明')
  await page.getByRole('link', { name: 'ホーム' }).click()
  await leave.getByRole('button', { name: '捨てて移る' }).click()
  await expect(page.getByRole('heading', { name: 'ホーム' })).toBeVisible()
  expect(errors).toEqual([])
})

test('編集できない表では、足すことも消すこともできず、理由が分かる', async ({ page }) => {
  await page.goto('/data/sales/memos')
  await login(page)
  await expect(page.getByText(/行は削除できません（主キーが無いため）。/)).toBeVisible()
  const memos = page.getByRole('table', { name: 'memos の行' })
  await expect(memos.getByText('主キーの無い表')).toBeVisible()
  await expect(memos.getByRole('button', { name: '削除' })).toHaveCount(0)
  await expect(memos.getByRole('button', { name: /を編集/ })).toHaveCount(0)

  await page.getByRole('link', { name: '残りの作業' }).click()
  await expect(page.getByText('ビューのため').first()).toBeVisible()
  await expect(page.getByRole('button', { name: '行を追加' })).toBeDisabled()
  await expect(page.getByRole('button', { name: /を編集/ })).toHaveCount(0)
  await expectAccessible(page)
})

/** 押したい所に当たるまで Tab を押す。マウスを使わずに届くことも確かめる */
async function tabTo(page: Page, target: Locator) {
  await expect(target).toBeVisible()
  for (let i = 0; i < 150; i++) {
    // oxlint-disable-next-line no-await-in-loop
    if (await target.evaluate((element) => element === document.activeElement)) return
    // oxlint-disable-next-line no-await-in-loop
    await page.keyboard.press('Tab')
  }
  throw new Error(`Tab で届かない: ${target}`)
}

test('キーボードだけで、ログインして、セルを直して反映できる（UI-042）', async ({ page }) => {
  const errors = watchErrors(page)
  await page.goto(`/data/sales/customers?${new URLSearchParams({ f: '["code","EQ","C003"]' })}`)
  await tabTo(page, page.getByLabel('メールアドレス'))
  await page.keyboard.type(ADMIN.email)
  await tabTo(page, page.getByLabel('パスワード'))
  await page.keyboard.type(ADMIN.password)
  await page.keyboard.press('Enter')

  const customer = page.getByRole('table', { name: '顧客 の行' }).getByRole('row', { name: /C003/ })
  await tabTo(page, customer.getByRole('button', { name: '電話番号を編集' }))
  await page.keyboard.press('Enter')
  await page.keyboard.type('03-0000-0002')
  await page.keyboard.press('Enter')
  await tabTo(page, page.getByRole('button', { name: '反映する' }))
  await page.keyboard.press('Enter')
  await tabTo(page, page.getByRole('alertdialog').getByRole('button', { name: '反映する' }))
  await page.keyboard.press('Enter')
  await expect(page.getByText('追加 0・変更 1・削除 0 を反映しました。')).toBeVisible()
  await expect(customer).toContainText('03-0000-0002')
  expect(errors).toEqual([])
})
