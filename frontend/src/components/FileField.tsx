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
import { useId } from 'react'

export interface FileFieldProps {
  label: string
  /** 選べる拡張子（例 .yaml,.yml） */
  accept: string
  onChange: (file: File | null) => void
}

/** ファイルを1つ選ぶ欄。make-you-chic-ui の FormField は専用の部品にしかラベルを結び付けないため、自分で結び付ける。 */
export function FileField({ label, accept, onChange }: FileFieldProps) {
  const id = useId()
  return (
    <div className="file-field">
      <label htmlFor={id}>{label}</label>
      <input
        id={id}
        type="file"
        accept={accept}
        onChange={(event) => onChange(event.currentTarget.files?.[0] ?? null)}
      />
    </div>
  )
}
