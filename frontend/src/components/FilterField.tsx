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
import './FilterField.css'
import { useId, type ReactNode } from 'react'

/** 絞り込みの欄の並び。項目の名前と入力欄を1行に置く（UI-005）。 */
export function FilterGrid({ children }: { children: ReactNode }) {
  return <div className="filter-grid">{children}</div>
}

/** 絞り込みの欄1つ。children は、渡した ID を入力欄に付けること */
export function FilterField({ label, children }: { label: string; children: (id: string) => ReactNode }) {
  const id = useId()
  return (
    <>
      <label htmlFor={id}>{label}</label>
      {children(id)}
    </>
  )
}
