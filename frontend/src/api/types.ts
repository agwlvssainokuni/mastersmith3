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
import type { IconName } from 'make-you-chic-ui'
import type { Operator } from '../components/operators'
import type { Language } from '../i18n'

/** アプリ全体の外観（UI-020） */
export interface Appearance {
  brand: 'blue' | 'green' | 'purple' | 'orange'
  fontFamily: 'sans' | 'serif'
}

export interface PublicSettings {
  passwordMinLength: number
  mailAvailable: boolean
  appearance: Appearance
}

export interface UserRow {
  id: number
  email: string
  displayName: string
  admin: boolean
  suspended: boolean
  failureCount: number
  lockedUntil: string | null
  language: Language
  registeredAt: string
  lastLoginAt: string | null
}

export interface InvitationRow {
  id: number
  email: string
  language: Language
  invitedBy: string
  invitedAt: string
  expiresAt: string
  expired: boolean
  mailStatus: 'SENDING' | 'SENT' | 'FAILED'
}

export interface Label {
  ja: string
  en: string
}

// ---- 作業ロールとメニュー（ROL-030〜032）

export interface RoleRef {
  id: number
  name: string
}

export interface WorkRole {
  /** 使っているロール。1つも持っていなければ null */
  current: RoleRef | null
  roles: RoleRef[]
}

export interface TableRef {
  schema: string
  name: string
}

export interface NavigationItem {
  label: Label
  icon: IconName | null
  /** 開くテーブル。見出しだけなら null */
  table: TableRef | null
  items: NavigationItem[]
}

export interface Navigation {
  /** 項目が1つも無い理由 */
  reason: 'NOT_CONFIGURED' | 'NOTHING_VISIBLE' | null
  items: NavigationItem[]
}

/** 自分の権限（ROL-032） */
export interface MyPermissions {
  role: RoleRef | null
  schemas: MySchema[]
}

export interface MySchema {
  name: string
  label: Label
  main: MainLevel
  create: boolean
  delete: boolean
  tables: MyTable[]
}

export interface MyTable {
  name: string
  label: Label
  view: boolean
  main: MainLevel
  create: boolean
  delete: boolean
  columns: { name: string; label: Label; main: MainLevel }[]
}

// ---- 業務データ（REC）

export type ValueType =
  | 'STRING'
  | 'INTEGER'
  | 'DECIMAL'
  | 'BOOLEAN'
  | 'DATE'
  | 'TIME'
  | 'DATETIME'
  | 'DATETIME_TZ'
  | 'TIME_TZ'
  | 'UUID'
  | 'BINARY'
  | 'OTHER'

/** できない理由（ROL-012） */
export type Denial =
  | 'VIEW'
  | 'WRITE_NOT_CONFIGURED'
  | 'NO_PRIMARY_KEY'
  | 'PRIMARY_KEY_NOT_READABLE'
  | 'PRIMARY_KEY_NOT_COMPARABLE'
  | 'PRIMARY_KEY'
  | 'NO_PERMISSION'
  | 'HIDDEN_BY_DSL'
  | 'UNSUPPORTED_TYPE'
  | 'REFERENCE_NOT_READABLE'

/** DSL の入力部品 */
export type FormPart =
  | 'text'
  | 'textarea'
  | 'checkbox'
  | 'switch'
  | 'radio'
  | 'select'
  | 'date'
  | 'datetime'
  | 'number'
  | 'password'
  | 'lookup'

export type SearchOperator = 'EQUALS' | 'CONTAINS' | 'RANGE' | 'CHOICE' | 'IN'

export type ListFormat = 'DATE' | 'DATETIME' | 'TIME' | 'NUMBER_GROUPED' | 'BOOLEAN_YES_NO' | 'BOOLEAN_ON_OFF'

export interface ColumnOption {
  value: string
  label: Label
}

export interface ColumnValidation {
  type: 'required' | 'minLength' | 'maxLength' | 'min' | 'max' | 'pattern' | 'unique'
  value: number | string | null
  message: Label | null
}

/** 値を選ぶ参照先（REC-030） */
export interface ColumnReference {
  source: 'REFERENCE' | 'LOOKUP'
  label: Label
  /** 検索して選ぶときの条件 */
  search: { name: string; label: Label; valueType: ValueType; operator: SearchOperator }[]
}

/** 一覧と編集のための列（REC-001） */
export interface ColumnDefinition {
  name: string
  label: Label
  type: string
  valueType: ValueType
  maxLength: number | null
  precision: number | null
  scale: number | null
  nullable: boolean
  primaryKey: boolean
  required: boolean
  /** 一覧か詳細に出す列か。出さない列も、条件には使える */
  shown: boolean
  /** 値を出さない列か */
  secret: boolean
  formPart: FormPart
  list: {
    visible: boolean
    order: number | null
    width: number | null
    sortable: boolean
    format: ListFormat | null
  }
  /** 検索の欄に最初から出す条件（REC-010） */
  search: { operator: SearchOperator; defaultValue: string | null; collapsed: boolean } | null
  detailVisible: boolean
  /** 条件を足すときに使える比べ方（REC-011） */
  operators: Operator[]
  options: ColumnOption[]
  validations: ColumnValidation[]
  reference: ColumnReference | null
  /** 変えられない理由 */
  update: Denial | null
  /** 作るときに入れられない理由 */
  create: Denial | null
}

export interface TableDefinition {
  version: string
  schema: string
  name: string
  label: Label
  view: boolean
  /** 主キーで1行を指せない理由 */
  open: Denial | null
  create: Denial | null
  update: Denial | null
  delete: Denial | null
  defaultSort: { column: string; descending: boolean }[]
  columns: ColumnDefinition[]
}

/** 参照先の選択肢（REC-031） */
export interface ReferenceOptions {
  /** 多すぎて一覧にできないか */
  tooMany: boolean
  items: { value: string; label: string | null }[]
}

/** 参照先の検索の結果（REC-032） */
export interface ReferencePage {
  columns: { name: string; label: Label; valueType: ValueType }[]
  rows: { value: string; label: string | null; values: (string | null)[] }[]
  page: number
  hasNext: boolean
}

export type RowValues = Record<string, string | null>

export interface Row {
  key: Record<string, string> | null
  rowVersion: string | null
  values: RowValues
  truncated: string[]
}

/** CSV を調べた結果（REC-041） */
export interface CsvImported {
  added: RowValues[]
  changed: { row: Row; values: RowValues }[]
  unchanged: number
}

export interface RowPage extends PageOf<Row> {
  definitionVersion: string
}

export interface PageOf<T> {
  items: T[]
  page: number
  size: number
  total: number
}

// ---- グループ・ロール・権限（ROL）

export interface Group {
  id: number
  name: string
  members: number
  /** 割り当てられているロールの名前 */
  roles: string[]
}

export interface Member {
  id: number
  displayName: string
  email: string
  suspended: boolean
}

export interface Role {
  id: number
  name: string
  users: number
  groups: number
}

export interface Assignments {
  users: Member[]
  groups: { id: number; name: string }[]
  /** グループを通して持つ利用者と、通しているグループの名前 */
  viaGroups: { user: Member; groups: string[] }[]
}

/** 利用者が持つロール */
export interface HeldRole {
  id: number
  name: string
  /** 直接の割り当てがあるか */
  direct: boolean
  /** 通しているグループの名前 */
  groups: string[]
}

export type MainLevel = 'NONE' | 'READ' | 'FULL'
export type ScopeLevel = 'SCHEMA' | 'TABLE' | 'COLUMN'

/** 実効の値と、それを決めた設定の階層 */
export interface Effective<T = MainLevel> {
  value: T
  level: ScopeLevel | null
}

export interface PermissionColumn {
  name: string
  label: Label
  type: string
  primaryKey: boolean
  foreignKey: boolean
  main: MainLevel | null
  effective: Effective
}

export interface PermissionTable {
  name: string
  label: Label
  view: boolean
  main: MainLevel | null
  create: boolean | null
  delete: boolean | null
  effective: Effective
  effectiveCreate: Effective<'ALLOW' | 'DENY'>
  effectiveDelete: Effective<'ALLOW' | 'DENY'>
  columns: PermissionColumn[]
}

export interface PermissionSchema extends Omit<PermissionTable, 'view' | 'columns'> {
  tables: PermissionTable[]
}

export interface PermissionValues {
  main: MainLevel | null
  create: boolean | null
  delete: boolean | null
}

export interface OrphanPermission extends PermissionValues {
  id: number
  role: string
  scope: string
  level: ScopeLevel
}

export interface PermissionChange {
  kind: 'ADDED' | 'CHANGED' | 'REMOVED'
  scope: string
  before: PermissionValues | null
  after: PermissionValues | null
}

/** ロールと権限の YAML を調べた結果（ROL-041） */
export interface RolesPreview {
  revision: string
  created: number
  replaced: number
  added: number
  changed: number
  removed: number
  roles: { name: string; action: 'CREATE' | 'REPLACE'; changes: PermissionChange[] }[]
  /** ファイルに無く、変わらないロール */
  untouched: string[]
  warningCount: number
  warnings: { location: string; line: number; scope: string }[]
}

// ---- DSL（DSL-030〜034）

export type DslSource = 'UPLOAD' | 'PASTE' | 'GENERATED' | 'RESTORE'

export interface DslRevision {
  id: number
  /** 適用のときに渡す識別。プレビューだけが持つ */
  previewId: string | null
  source: DslSource
  hash: string
  submittedBy: string | null
  submittedAt: string
  appliedBy: string | null
  appliedAt: string | null
}

export interface DslStatus {
  state: 'NOT_APPLIED' | 'APPLIED' | 'UNREADABLE'
  applied: DslRevision | null
  preview: DslRevision | null
  /** 指すテーブルが無く、出していないメニューの項目 */
  droppedMenuItems: number
  targetConfigured: boolean
}

export type DslChange = 'ADDED' | 'REMOVED' | 'CHANGED' | 'UNCHANGED'

export interface DslMenu {
  label: Label
  icon: string | null
  table: TableRef | null
  items: DslMenu[]
}

export interface DslSchemaDiff {
  name: string
  label: Label
  change: DslChange
  tables: {
    name: string
    label: Label
    change: DslChange
    /** 変わった項目の名前（例 primaryKey） */
    items: string[]
    columns: { name: string; change: DslChange; items: string[] }[]
  }[]
}

export type DslWarningKind =
  | 'TARGET_UNCONFIGURED'
  | 'TARGET_UNAVAILABLE'
  | 'SCHEMA_MISMATCH'
  | 'TABLE_MISSING'
  | 'COLUMN_MISSING'
  | 'TYPE_MISMATCH'

export interface DslPreview {
  preview: DslRevision
  summary: {
    tables: number
    views: number
    columns: number
    menus: DslMenu[]
    missingLabels: { path: string; language: Language }[]
    missingLabelCount: number
  }
  /** 比べる相手（適用中の DSL）があるか */
  applied: boolean
  diff: DslSchemaDiff[]
  warnings: { kind: DslWarningKind; path: string; message: string }[]
}

/** DSL の誤り（DSL-010） */
export interface DslError {
  kind: string
  line: number | null
  column: number | null
  path: string
  message: string
}

// ---- 監査（UI-030）

export interface AuditRow {
  id: number
  occurredAt: string
  type: string
  result: 'SUCCESS' | 'FAILURE'
  reason: string | null
  /** 操作した人。分からなければ null */
  actor: string | null
  target: string | null
}

export interface AuditDetail {
  event: AuditRow
  /** 種類ごとの項目 */
  detail: Record<string, unknown>
  traceId: string | null
}

export interface AuditOptions {
  types: string[]
  users: { id: number; name: string }[]
}
