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

import { createContext, use } from 'react'
import type { Navigation, WorkRole } from '../api/types'
import type { Loaded } from '../api/useApi'

/** 作業ロールと、それで決まる業務のメニュー。枠（Shell）が読み、中の画面と分け合う */
export interface Workspace {
  workRole: Loaded<WorkRole>
  navigation: Loaded<Navigation>
  /** 作業ロールを切り替えたときに開いていた場所。そのテーブルが見えなくなっていたら、ホームへ移る（UI-002） */
  switchedAt: string | null
  /** 権限か DSL が変わった後に、作業ロールとメニューを読み直す */
  reload: () => void
  /**
   * 作業ロールを切り替える前に確かめることを登録する。
   *
   * @param ask 切り替えてよければ true
   * @returns 登録を外すもの
   */
  guard: (ask: () => Promise<boolean>) => () => void
}

export const WorkspaceContext = createContext<Workspace | null>(null)

export function useWorkspace(): Workspace {
  const workspace = use(WorkspaceContext)
  if (workspace === null) throw new Error('ログインの後の画面だけで使う')
  return workspace
}

/** テーブルの画面の URL（UI-003） */
export function tablePath(schema: string, table: string): string {
  return `/data/${encodeURIComponent(schema)}/${encodeURIComponent(table)}`
}
