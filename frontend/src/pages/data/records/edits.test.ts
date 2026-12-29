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
import { describe, expect, it } from 'vitest'
import { countOf, NO_EDITS, reduceEdits, rowId, toChanges, type BaseRow, type EditAction, type Edits } from './edits'

const base = (id: string, values: Record<string, string | null> = {}): BaseRow => ({
  key: { id },
  rowVersion: `v${id}`,
  values: { id, name: 'a', note: null, ...values },
  truncated: [],
})
const run = (...actions: EditAction[]): Edits => actions.reduce(reduceEdits, NO_EDITS)
const one = base('1')
const ID = rowId(one.key)

describe('未反映の変更（REC-020）', () => {
  it('元の値に戻したセルは、変更から外れる', () => {
    const changed = run(
      { type: 'set', id: ID, base: one, column: 'name', value: 'b' },
      { type: 'set', id: ID, base: one, column: 'note', value: '' },
    )
    expect(changed.updated.get(ID)?.values).toEqual({ name: 'b', note: '' })

    const back = reduceEdits(changed, { type: 'set', id: ID, column: 'name', value: 'a' })
    expect(back.updated.get(ID)?.values).toEqual({ note: '' })
    expect(countOf(reduceEdits(back, { type: 'set', id: ID, column: 'note', value: null }))).toBe(0)
  })

  it('空の文字と NULL は、別の値として扱う', () => {
    const edits = run({ type: 'set', id: ID, base: one, column: 'note', value: '' })
    expect(edits.updated.get(ID)?.values).toEqual({ note: '' })
  })

  it('途中で切れた値と同じでも、変更として残す', () => {
    const long = { ...one, truncated: ['name'] }
    expect(countOf(run({ type: 'set', id: ID, base: long, column: 'name', value: 'a' }))).toBe(1)
  })

  it('削除 → 変更 → 追加の順に並べ、番号から行を引ける', () => {
    const edits = run(
      { type: 'add', id: 'new-1', values: {} },
      { type: 'set', id: 'new-1', column: 'name', value: 'x' },
      { type: 'set', id: ID, base: one, column: 'name', value: 'b' },
      { type: 'delete', base: base('2') },
    )
    const { ids, changes } = toChanges(edits)
    expect(changes).toEqual([
      { operation: 'DELETE', key: { id: '2' }, rowVersion: 'v2', values: {} },
      { operation: 'UPDATE', key: { id: '1' }, rowVersion: 'v1', values: { name: 'b' } },
      { operation: 'CREATE', values: { name: 'x' } },
    ])
    expect(ids).toEqual([rowId({ id: '2' }), ID, 'new-1'])
  })

  it('1行だけを保存して断られても、ほかの行の変更と誤りは残る（REC-021）', () => {
    const edits = run(
      { type: 'set', id: ID, base: one, column: 'name', value: 'b' },
      { type: 'add', id: 'new-1', values: {} },
      { type: 'reject', ids: [ID], errors: [{ index: 0, column: 'name', reason: 'TOO_LONG', current: null }] },
    )
    expect(toChanges(edits, 'new-1')).toEqual({ ids: ['new-1'], changes: [{ operation: 'CREATE', values: {} }] })
    const rejected = reduceEdits(edits, {
      type: 'reject',
      ids: ['new-1'],
      errors: [{ index: 0, column: 'name', reason: 'REQUIRED', current: null }],
    })
    expect([...rejected.problems.keys()]).toEqual([ID, 'new-1'])
  })

  it('誤りは、その列を直すと消える', () => {
    const edits = run(
      { type: 'set', id: ID, base: one, column: 'name', value: 'b' },
      {
        type: 'reject',
        ids: [ID],
        errors: [
          { index: 0, column: 'name', reason: 'TOO_LONG', current: null },
          { index: 0, column: 'note', reason: 'NOT_NULL', current: null },
        ],
      },
    )
    expect(edits.problems.get(ID)).toHaveLength(2)
    const fixed = reduceEdits(edits, { type: 'set', id: ID, column: 'name', value: 'c' })
    expect(fixed.problems.get(ID)).toEqual([{ column: 'note', reason: 'NOT_NULL' }])
  })
})

describe('同時編集（REC-024）', () => {
  const current = { ...base('1', { name: 'z', note: 'someone' }), rowVersion: 'v1b' }
  const conflicted = run(
    { type: 'set', id: ID, base: one, column: 'name', value: 'b' },
    { type: 'reject', ids: [ID], errors: [{ index: 0, column: null, reason: 'ROW_CHANGED', current }] },
  )

  it('今の値の上に、自分の変更を重ねる', () => {
    const edits = reduceEdits(conflicted, { type: 'rebase', id: ID })
    expect(edits.updated.get(ID)).toEqual({ base: current, values: { name: 'b' } })
    expect(edits.conflicts.size + edits.problems.size).toBe(0)
  })

  it('同じ値に変えていたなら、変更は残らない', () => {
    const same = { ...current, values: { ...current.values, name: 'b' } }
    const edits = reduceEdits({ ...conflicted, conflicts: new Map([[ID, same]]) }, { type: 'rebase', id: ID })
    expect(countOf(edits)).toBe(0)
  })

  it('自分の変更を捨てる', () => {
    const edits = reduceEdits(conflicted, { type: 'revert', id: ID })
    expect(countOf(edits) + edits.conflicts.size + edits.problems.size).toBe(0)
  })
})

it('主キーの列の順が違っても、同じ行とみなす', () => {
  expect(rowId({ a: '1', b: '2' })).toBe(rowId({ b: '2', a: '1' }))
  expect(rowId({ a: '1' })).not.toBe(rowId({ b: '1' }))
})
