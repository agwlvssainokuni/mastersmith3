# 02 共通の決まり（`COM`）

## 1. API の共通の形

### COM-001 要求と応答

- API は `/api/` の下に置き、JSON でやり取りします。管理者だけが使う API は `/api/admin/` の下に置きます。
- スキーマ・テーブル・列の名前と、データの値は、URL に載せず本文で送ります。そのため、データの検索も `POST` です。
- 一覧は `page`（1 から）と `size` を受け、`items`・`page`・`size`・`total` を返します。管理の一覧の `size` は 20 です。
- 知らない項目は読み捨てます。
- 名前や説明の長さは、UTF-16 の単位で数えます（絵文字や「𠮷」は 2 と数える）。対象DB の列の値だけは、文字の数で数えます（`REC-022`）。

### COM-002 エラー応答

エラーはすべて同じ形（`application/problem+json`）で返します。

```json
{
  "title": "入力に誤りがあります",
  "status": 400,
  "detail": "赤い項目を直してから、もう一度実行してください。",
  "code": "VALIDATION_FAILED",
  "traceId": "4bf92f3577b34da6a3ce929d0e0e4736",
  "fieldErrors": [{ "field": "email", "reason": "INVALID_VALUE" }]
}
```

- 画面の分岐には `code` を使います。`CONFLICT` には `reason` を付け、理由ごとの説明を `detail` に入れます。`title` と `detail` は `Accept-Language` に合わせて日本語か英語で返します。どちらにも当たらなければ日本語です。
- 項目の誤りは `fieldErrors` に、見つかったものを**すべて**、要求の項目の順に並べます。1つの項目には理由を1つだけ載せます。
- 送ったファイル（権限の YAML と CSV）の誤りは `errors` に、場所（例 `roles.営業.schemas.sales.main`）・行・理由を、見つかったもの**すべて**、行の順に並べます。DSL の誤りだけは、理由の代わりに文言を返します（`DSL-020`）。
- 行の誤り（`07-records.md` の `REC-022`・`REC-023`）は `rowErrors` に、変更の番号・列・理由を並べます。
- SQL・例外の文言・スタックトレース・入れた値は載せません。

### COM-003 項目の誤りの理由

`REQUIRED`・`TOO_SHORT`・`TOO_LONG`・`TOO_COMMON`（よく使われるパスワード）・`INVALID_VALUE`・`INVALID_CHARACTER`・`MISMATCH`・`DUPLICATE`・`NOT_ALLOWED`・`OUT_OF_RANGE`・`TOO_MANY_DIGITS`・`NOT_A_CHOICE`・`PATTERN_MISMATCH`・`PATTERN_TIMEOUT`（正規表現の照合が終わらない）・`NOT_NULL`・`MALFORMED`（書き方が正しくなく読めない）・`UNKNOWN_FIELD`・`UNSUPPORTED_VERSION`・`NOT_FOUND`（指した相手が無い）。行の誤りには、`REC-023` の区分と、できない理由（`ROL-012`）も使います

### COM-004 `code` の一覧

| `code` | 状態 | 意味 |
|---|---|---|
| `VALIDATION_FAILED` | 400 | 入力の誤り |
| `MALFORMED_REQUEST` | 400 | 本文を読めない |
| `AUTHENTICATION_REQUIRED` | 401 | ログインが要る |
| `AUTHENTICATION_FAILED` | 401 | ログインできない |
| `REFRESH_FAILED` | 401 | トークンを更新できない |
| `REFRESH_CONFLICT` | 409 | 別のタブが先に更新した |
| `ACCESS_DENIED` | 403 | 権限が無い |
| `ORIGIN_NOT_ALLOWED` | 403 | 別のサイトからの要求 |
| `NOT_FOUND` | 404 | 対象が無い、または見る権限が無い |
| `METHOD_NOT_ALLOWED`・`UNSUPPORTED_MEDIA_TYPE`・`PAYLOAD_TOO_LARGE` | 405・415・413 | 要求の形が合わない |
| `TOO_MANY_REQUESTS` | 429 | 短い時間に要求が多すぎる |
| `CONFLICT` | 409 | 今の状態ではできない（`reason` に理由） |
| `REVISION_CHANGED` | 409 | 確認した後に内容が変わった |
| `CHANGES_REJECTED` | 409 | 変更を反映できない（`rowErrors` に行ごとの理由） |
| `DSL_INVALID` | 422 | DSL が検証を通らない（`errors` と `errorCount`） |
| `DSL_BUSY` | 503 | DSL の重い処理が進んでいる |
| `TARGET_DB_NOT_CONFIGURED` | 503 | 対象DB の設定が無い |
| `TARGET_DB_UNAVAILABLE` | 503 | 対象DB につながらない、または混んでいる |
| `TARGET_DB_TIMEOUT` | 504 | 対象DB の時間切れ |
| `TARGET_DB_MISMATCH` | 409 | DSL と対象DB が合わない（DSL を直す必要がある） |
| `RESULT_UNKNOWN` | 503 | 対象DB に保存できたか確かめられない（確定の途中で切れた） |
| `MAIL_NOT_CONFIGURED` | 503 | メールの設定が無い |
| `INTERNAL_ERROR` | 500 | 想定外の失敗 |

- 対象DB の失敗では、自動でやり直しません。`TARGET_DB_UNAVAILABLE` には `Retry-After: 5` を付けます。

## 2. アクセスの水準

### COM-010 3つの水準

| 水準 | 対象 |
|---|---|
| 公開 | ログイン・トークンの更新・ログアウト・登録の完了・パスワードの再設定・画面の設定の読み取り（`GET /api/public-settings`）・ヘルスチェック |
| ログイン | 上と下のほかのすべて |
| 管理者 | `/api/admin/**` |

- `GET /api/public-settings` は、ログインの前の画面にも要るもの（パスワードの最小の文字数・メールを使えるか・外観の設定）だけを返します。
- 管理者か、止められていないかは、トークンの中身ではなく、要求のたびに内部DB の値で判定します。権限を外した・止めた効果は、次の要求から出ます。
- 画面で隠すことを、サーバーの判定の代わりにしません。
- 見る権限の無いスキーマ・テーブル・列は、存在しないものと同じ応答にします。

**AC**

| 状況 | 結果 |
|---|---|
| 一般の利用者が `/api/admin/users` を呼ぶ | 403 `ACCESS_DENIED` |
| 管理者の印を外された直後、古いトークンで `/api/admin/users` | 403 |
| 止められた直後、古いトークンで任意の API | 401 |
| 権限の無いテーブルと、DSL に無いテーブル | どちらも 404 `NOT_FOUND` で同じ本文 |

## 3. セキュリティ

### COM-020 応答のヘッダー

- `Content-Security-Policy`（`default-src 'self'` を基本にし、インラインのスクリプトを許さない）、`X-Content-Type-Options`、`X-Frame-Options: DENY`、`Referrer-Policy: same-origin` を付けます。HTTPS のときは `Strict-Transport-Security` も付けます。
- API の応答には `Cache-Control: no-store` を付けます。

### COM-021 別のサイトからの要求

- Cookie を使う API（トークンの更新・ログアウト）は、`Origin` ヘッダーが自分のサイトと同じときだけ受け付けます。ほかは 403 `ORIGIN_NOT_ALLOWED` です。
- 別のサイトからの呼び出し（CORS）は許しません。

### COM-022 要求の回数

- ログイン・登録の完了・パスワードの再設定・パスワードの変更は、接続元ごとに1分 `MS_AUTH_REQUESTS_PER_MINUTE` 回（既定 20）までです。超えたら 429 `TOO_MANY_REQUESTS` です。

### COM-023 SQL の組み立て

- 対象DB の SQL に入れる名前（スキーマ・テーブル・列）は、適用中の DSL にあるものと照らし、DB ごとの引用符で囲みます。要求の文字列をそのまま SQL につなぎません。
- 値はすべてバインド変数で渡します。

**AC**: スキーマ・テーブル・列・主キーの列の名前に `x" = 1 OR 1=1 --` を入れた要求は、すべての API で 400 か 404 になり、対象DB に SQL が流れない。

## 4. 監査の記録

### COM-030 記録の決まり

- 成功は、業務の処理が確定した**後**に残します。取り消された処理を成功として残しません。
- 失敗と拒否は、業務の処理とは別のトランザクションで、その場で残します。業務の処理が取り消されても残ります。
- 監査を書けなくても業務の結果は変えず、`ERROR` のログを出します。
- 記録は、アプリから変えることも消すこともできません。保存期間の設定と自動の削除はありません。

### COM-031 記録の項目

| 項目 | 内容 |
|---|---|
| 日時 | 起きた時点（UTC） |
| 種類 | `COM-032` |
| 結果 | `SUCCESS`・`FAILURE` |
| 理由 | 失敗のときの区分 |
| 操作した人 | 利用者（分からなければ空） |
| 対象 | 対象を表す文字（例 `sales.customers`・ロールの名前） |
| 詳細 | 種類ごとの項目（JSON） |
| `traceId` | 要求の番号 |

- 操作した人は、番号に加えて、その時点の名前も残します。後で名前を変えても、記録は変わりません。
- 対象や詳細が長すぎるときは、切るか詳細を省いて、起きたこと自体は必ず残します。
- 接続元の IP アドレスは記録しません。

### COM-032 種類の一覧

| 分野 | 種類 | 失敗も残す | 詳細に入れるもの |
|---|---|---|---|
| 認証 | `LOGIN`・`LOGOUT`・`ACCOUNT_LOCKED`・`TOKEN_REUSED` | ○（`LOGIN`） | 失敗の理由。存在しない利用者なら入力のメールアドレスの伏せ字 |
| 利用者 | `INVITATION_ISSUED`・`INVITATION_RESENT`・`INVITATION_CANCELLED`・`REGISTRATION_COMPLETED`・`USER_UPDATED`・`ADMIN_GRANTED`・`ADMIN_REVOKED`・`USER_SUSPENDED`・`USER_RESUMED`・`LOGIN_FAILURES_RESET`・`PASSWORD_CHANGED`・`PASSWORD_RESET` | ○ | 対象の利用者 |
| DSL | `DSL_GENERATED`・`DSL_SUBMITTED`・`DSL_REJECTED`・`DSL_PREVIEW_DISCARDED`・`DSL_APPLIED`・`DSL_EXPORTED` | ○（`DSL_REJECTED`） | DSL の識別（ハッシュ）・出どころ・最初の誤りの種類 |
| グループとロール | `GROUP_CREATED`・`GROUP_RENAMED`・`GROUP_DELETED`・`GROUP_MEMBER_ADDED`・`GROUP_MEMBER_REMOVED`・`ROLE_CREATED`・`ROLE_RENAMED`・`ROLE_DELETED`・`ROLE_ASSIGNED`・`ROLE_UNASSIGNED`・`ROLE_PERMISSION_CHANGED`・`ROLES_EXPORTED`・`ROLES_IMPORTED`・`WORK_ROLE_SWITCHED` | ○（消す・取込） | 対象のロールと、人かグループ、範囲、**変える前と後の値** |
| データ | `RECORDS_APPLIED`・`RECORDS_EXPORTED`・`BULK_DATA_READ` | ○ | 作業ロール・件数。`RECORDS_APPLIED` は行ごとの操作・主キー・変えた列の名前（値は入れない） |
| 外観 | `APPEARANCE_CHANGED` | — | 変える前と後の値 |

- `BULK_DATA_READ` は、1回の応答で返した行の数が `MS_BULK_ACCESS_THRESHOLD` 以上のときに残します。
- 管理の API の 403 は、`ACCESS_DENIED` として残します。
- 対象の番号が存在しないための 404 と、自分の設定（`USR-030`）の入力の誤りは残しません。

**AC**

| 状況 | 結果 |
|---|---|
| パスワードを間違える | `LOGIN`・`FAILURE` が1件、内部DB に残る |
| 反映が一意制約で失敗する | `RECORDS_APPLIED`・`FAILURE` が1件。成功の記録は無い |
| ロールの `sales.customers` を `READ` から `FULL` に変える | 詳細にロールの名前・範囲・`READ`・`FULL` がある |
| 反映が成功する | 対象DB の確定の後に `SUCCESS` が1件。詳細に主キーと変えた列の名前があり、列の値は無い |
