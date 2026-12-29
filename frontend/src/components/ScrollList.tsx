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

import type { ReactNode } from 'react'

/** 高さを抑えて、中だけを送れる枠。中に押せるものが無くても、キーボードで送れるようにする（UI-042）。 */
export function ScrollList(props: { className?: string; busy?: boolean; children: ReactNode }) {
  const { className = '', busy, children } = props
  return (
    // oxlint-disable-next-line jsx-a11y/no-noninteractive-tabindex -- 焦点を当てられないと、矢印のキーで送れない
    <div className={`scroll-list ${className}`} tabIndex={0} aria-busy={busy}>
      {children}
    </div>
  )
}
