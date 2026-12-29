# 06 DSL（`DSL`）

DSL は、画面の決まりを書いた YAML です。書式の版は 2 で、mastersmith2 と同じです。

## 1. 書式

### DSL-001 規範

- 書式の規範は `backend/src/main/resources/dsl/dsl-schema-v2.json`（JSON Schema）です。`GET /dsl/dsl-schema-v2.json` で、ログインなしで取り出せます。エディターでの補完と検証に使えます。
- JSON Schema で表せない決まりは `DSL-011` にあります。

### DSL-002 主な項目

| 場所 | 意味 |
|---|---|
| `version` | `2` だけ |
| `menus[]` | メニューの木。`label`・`icon`・`table`（`schema` と `name`）・`items`。深さは5段まで |
| `schemas.<名前>` | スキーマ。ちょうど1つ。`label`・`tables` |
| `tables.<名前>` | `label`・`view`・`primaryKey`・`foreignKeys`・`columns` |
| `columns.<名前>` | `label`・`dbType`・`formPart`・`search`・`list`・`detail`・`validations`・`options` |

- 表示名（`label`）は日本語と英語です。空の文字なら、画面ではもう一方の言語の名前、それも無ければ物理名を出します。
- `search` は、検索の欄に最初から出す条件です（`REC-010`）。`list` は一覧、`detail` は詳細と入力の画面に出すかです。
- `options` は選択肢の出どころです: `FIXED`（DSL に書く）・`REFERENCE`（ほかのテーブルの値から選ぶ）・`LOOKUP`（ほかのテーブルを検索して選ぶ）。
- `validations` は `required`・`minLength`・`maxLength`・`min`・`max`・`pattern`・`unique` です。

## 2. 検証

### DSL-010 段の順

上から順に確かめ、誤りのあった段で止めます。1〜4 段目は最初の1件、5・6 段目は見つかったものをすべて返します。

| 段 | 内容 | 誤りの種類 |
|---|---|---|
| 1 | 大きさ（`MS_DSL_MAX_SIZE`）。1行は 65,536 文字まで | `SIZE_LIMIT` |
| 2 | UTF-8 の YAML として読める。文書は1つ | `SYNTAX` |
| 3 | 深さ 50 まで、コレクションの別名 100 個まで、別名を展開した後の要素 100 万個まで、タグなし、重なるキーなし | `DEPTH_LIMIT`・`ALIAS_LIMIT`・`FORBIDDEN_TAG`・`DUPLICATE_KEY` |
| 4 | 版が 2 | `UNSUPPORTED_VERSION` |
| 5 | JSON Schema に合う | `SYNTAX` |
| 6 | 意味（`DSL-011`） | `SEMANTIC` |

### DSL-011 意味の決まり

- スキーマはちょうど1つ。
- メニューの指すテーブルが DSL にある。項目には、テーブルか子がある。深さは5段まで。
- 外部キーと選択肢の参照先のテーブルが、同じスキーマにある。主キー・外部キー・選択肢・参照の一覧の列が、そのテーブルにある。
- `list.order` がテーブルの中で重ならない。
- `formPart` と `options.source` が合う: `select`・`radio` は `FIXED` か `REFERENCE`、`lookup` は `LOOKUP`、ほかは無し。`FIXED` の値は重ならない。
- `min` ≦ `max`、`minLength` ≦ `maxLength`。
- `pattern` は Java の正規表現として正しく、1,000 文字まで。

mastersmith2 が誤りにしないもの（空の表示名、合わない `list.format`、知らないアイコンなど）は、ここでも誤りにしません。mastersmith2 で適用できた DSL は、すべて適用できます。

### DSL-012 照らし合わせの警告

- プレビューでは、対象DB の今の構造と比べ、違いを警告として出します。適用は止めません: テーブルが無い・列が無い・型が違う・スキーマの名前が違う・対象DB を読めない・設定が無い。
- 型は、名前（大文字と小文字を区別しない）と、DSL に書いてある長さ・桁を比べます。

### DSL-020 誤りの返し方

- 422 `DSL_INVALID` で、`errors`（先頭の 100 件）と `errorCount`（全部の件数）を返します。1件は、種類・行・列・場所（例 `schemas.sales.tables.orders.columns.status.options`）・画面の言語の文言です。
- 文言に入れるのは、DSL に書かれた名前と値の先頭 100 文字だけです。

## 3. 管理 `/api/admin/dsl`

### DSL-030 API

| メソッドと道 | 内容 |
|---|---|
| `GET /api/admin/dsl` | 今の状態。適用中の版・プレビュー・起動時に読めなかったか |
| `POST …/preview?source=UPLOAD\|PASTE` | DSL（`application/yaml`）を検証して、プレビューに置く |
| `POST …/preview/generate` | 対象DB の構造から DSL を作り、プレビューに置く |
| `GET …/preview` | プレビューの要約・適用中との差・警告 |
| `DELETE …/preview` | プレビューを捨てる |
| `GET …/preview/download` | プレビューの DSL を取り出す |
| `POST …/apply` | プレビューを適用する（`previewId`） |
| `GET …/revisions` | 適用の履歴 |
| `POST …/revisions/{番号}/restore` | 履歴の版を、プレビューに戻す |
| `GET …/revisions/{番号}/download` | 履歴の版の DSL を取り出す |

- 識別は、受け取ったままのバイト列の SHA-256 です。取り出すときも、受け取ったままを返します。
- プレビューはアプリ全体で1つです。新しく置くと、前のものは置き換わります。
- 適用は、画面で見ていたプレビューの `previewId` を送ります。置き換わっていれば 409 `REVISION_CHANGED` で止めます。
- 履歴は新しい順に `MS_DSL_HISTORY_LIMIT` 件を残します。
- 検証と生成は、アプリ全体で同時に1つだけ行います。重なると 503 `DSL_BUSY` です。

### DSL-031 プレビューの中身

- 要約: テーブル・ビュー・カラムの数、メニューの木、表示名の足りない場所（先頭の 100 件と全部の件数）。
- 差: 適用中と比べて、増えた・減った・変わったテーブルとカラム、変わった項目の名前。
- 警告: `DSL-012`。

### DSL-032 起動時

- 起動時に、適用中の版を読みます。読めないとき（書式の変更など）は `ERROR` を出し、適用中の DSL が無い状態で起動を続けます。状態の画面にそう出します。履歴は消しません。
- 深すぎるメニューだけは、深い枝を落として読み、落とした数を状態の画面に出します。

**AC**

| 状況 | 結果 |
|---|---|
| mastersmith2 が作った DSL を貼り付ける | そのまま検証を通り、適用できる |
| 意味の誤りが3つある DSL | 3件すべての行・場所・文言が出る。プレビューは前のまま |
| P1 を見ている間に別の管理者が P2 を置き、P1 を適用する | 409。適用中も P2 も変わらない |
| 適用した直後に業務のメニューを開く | 新しい DSL に従う |
| 前の版を戻して適用する | 履歴の先頭に、出どころ「履歴から」で入る |

## 4. 生成

### DSL-040 作り方

- 対象DB の設定のスキーマ1つの、テーブルとビューをすべて書き出します。テーブルは名前の順（大文字と小文字を区別しない）、カラムは DB の順です。同じ構造からは、いつも同じ DSL ができます。
- 1行目は `# generated from the target database schema by MasterSmith` です。
- 表示名は、日本語が DB のコメント（無ければ物理名）、英語が物理名です。
- メニューは1段で、テーブルごとに1項目です。
- `required` は、NULL にできず既定値も自動採番も無い列に付けます。`maxLength` は、長さの決まった文字の列に付けます。

### DSL-041 型ごとの初期値

| 分類 | 型の例 | `formPart` | 検索 | 一覧 | 詳細 | `format` |
|---|---|---|---|---|---|---|
| 短い文字（255 まで） | `varchar(50)` | `text` | `CONTAINS` | ○ | ○ | — |
| 長い文字 | `text`・`varchar(2000)` | `textarea` | `CONTAINS` | — | ○ | — |
| 数 | `int`・`decimal` | `number` | `RANGE` | ○ | ○ | `NUMBER_GROUPED` |
| 真偽 | `boolean`・`tinyint(1)`・`bit(1)` | `checkbox` | `CHOICE` | ○ | ○ | `BOOLEAN_YES_NO` |
| 日付 | `date` | `date` | `RANGE` | ○ | ○ | `DATE` |
| 日時 | `datetime`・`timestamp`・`timestamptz` | `datetime` | `RANGE` | ○ | ○ | `DATETIME` |
| 時刻 | `time`・`timetz` | `text` | `EQUALS` | ○ | ○ | `TIME` |
| ほか | `json`・`enum`・`bytea` | `text` | — | — | — | — |

- 主キーの列の検索は `EQUALS` です。最初の主キーの列を、既定の並び（昇順）にします。
- 1列だけの外部キーの列は、`formPart` を `select`、`options` を `REFERENCE`（参照先のテーブルと列）、検索を `CHOICE` にします。
- 型の名前は DB の返した名前です。MySQL と MariaDB の符号なしの整数は `int unsigned` のように書きます。日時の秒の小数の桁は、DB の既定と違うときだけ `precision` に書きます。

**AC**（対象DB の3種類）: 見本のスキーマから生成した DSL が検証を通り、照らし合わせの警告が0件で、2回生成すると同じ識別になる。
