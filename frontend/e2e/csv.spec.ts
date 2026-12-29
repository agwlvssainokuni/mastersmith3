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
import { expect, test, type Page } from '@playwright/test'
import { apply, closeDialog, expectAccessible, login, prepare, resetPreferences, watchErrors } from './helpers'

test.beforeEach(async ({ request }) => {
  await resetPreferences(request)
  await prepare(request)
})

const grid = (page: Page) => page.getByRole('table', { name: 'visits の行' })

async function exportCsv(page: Page): Promise<string> {
  await page.getByRole('button', { name: 'CSV 出力' }).click()
  const downloading = page.waitForEvent('download')
  await page.getByRole('dialog').getByRole('button', { name: '出力する' }).click()
  const download = await downloading
  expect(download.suggestedFilename()).toMatch(/^visits-\d{8}-\d{4}\.csv$/)
  return readFile(await download.path(), 'utf8')
}

async function chooseCsv(page: Page, content: string) {
  const dialog = page.getByRole('dialog')
  await dialog
    .getByLabel('ファイル')
    .setInputFiles({ name: 'visits.csv', mimeType: 'text/csv', buffer: Buffer.from(content) })
  await dialog.getByRole('button', { name: '読み込む' }).click()
}

test('参照先から選び、CSV に出力して直し、取り込んで反映する', async ({ page }) => {
  const errors = watchErrors(page)
  await page.goto('/data/sales/visits')
  await login(page)

  // 参照先から選ぶ。行の詳細からも選べる
  const first = grid(page).getByRole('row').nth(1)
  await first.getByRole('button', { name: 'customer_codeを編集' }).click()
  await grid(page).getByRole('button', { name: 'customer_codeを選ぶ' }).click()
  const dialog = page.getByRole('dialog')
  await expect(dialog.getByRole('button', { name: 'C001 を選ぶ' })).toBeVisible()
  await dialog.getByLabel('名前').fill('鈴木')
  await dialog.getByRole('button', { name: '検索する' }).click()
  await expect(dialog.getByRole('row')).toHaveCount(2)
  await expectAccessible(page)
  await dialog.getByRole('button', { name: 'C002 を選ぶ' }).click()
  await expect(first).toContainText('C002 鈴木工業')
  await first.getByRole('button', { name: '詳細' }).click()
  await dialog.getByRole('button', { name: 'customer_codeを選ぶ' }).click()
  await page.getByRole('dialog', { name: 'customer_codeを選ぶ' }).getByRole('button', { name: 'C001 を選ぶ' }).click()
  await closeDialog(dialog)
  // 元の値に戻したので、変更は残らない
  await expect(page.getByText(/^未反映/)).toHaveCount(0)

  // 出力して、そのまま取り込むと、変わるところは無い
  const content = await exportCsv(page)
  const lines = content.split('\r\n')
  expect(lines[0]).toBe('\uFEFFid,title,visited_on,done,minutes,customer_code')
  expect(lines).toHaveLength(62)
  await page.getByRole('button', { name: 'CSV 取込' }).click()
  await expectAccessible(page)
  await chooseCsv(page, content)
  await expect(dialog.getByText('変わるところはありません（同じ行 60）。')).toBeVisible()

  // 誤りは、行と列を示す。何も読み込まない
  await chooseCsv(page, content.replace(/^55,訪問55,([^,]*),false,55/m, '55,訪問55,$1,false,多い'))
  await expect(dialog.getByRole('row', { name: '56 minutes 正しい形で入力してください。' })).toBeVisible()
  await expectAccessible(page)

  // 直した行と足した行だけが、未反映の変更になる
  await chooseCsv(page, `${content.replace('訪問55', '"訪問55, 改"')},CSV の訪問,2027/1/5,TRUE,5,C002\r\n`)
  await expect(page.getByText('未反映: 追加 1・変更 1・削除 0')).toBeVisible()
  await expect(dialog.getByRole('row', { name: /^変更 55/ })).toContainText('訪問55, 改')
  await expect(dialog.getByRole('row', { name: /^追加/ })).toContainText('2027-01-05')
  await expectAccessible(page)
  await closeDialog(dialog)

  // 未反映の変更があるうちは、次の CSV を取り込めない
  await page.getByRole('button', { name: 'CSV 取込' }).click()
  await expect(dialog.getByText('未反映の変更があります。')).toBeVisible()
  await closeDialog(dialog)
  await apply(page)
  await expect(page.getByText('追加 1・変更 1・削除 0 を反映しました。')).toBeVisible()

  // 絞り込んだ分だけを出力する
  await page.goto(
    `/data/sales/visits?${new URLSearchParams({ f: '["title","IN","訪問55, 改","CSV の訪問"]', sort: 'id', dir: 'desc' })}`,
  )
  await expect(page.getByText('1–2 / 2 件')).toBeVisible()
  const filtered = await exportCsv(page)
  expect(filtered.split('\r\n').slice(1, 3)).toEqual([
    expect.stringMatching(/^\d+,CSV の訪問,2027-01-05,true,5,C002$/),
    expect.stringMatching(/^55,"訪問55, 改",/),
  ])
  expect(errors).toEqual([])
})
