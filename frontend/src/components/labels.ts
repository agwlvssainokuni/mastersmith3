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

import type { Label } from '../api/types'

/** 今の言語の表示名。空なら、もう一方の言語の名前、それも無ければ物理名（DSL-011） */
export function labelText(label: Label, language: string, name: string): string {
  const [mine, other] = language === 'en' ? [label.en, label.ja] : [label.ja, label.en]
  return mine.trim() || other.trim() || name
}
