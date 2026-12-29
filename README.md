# MasterSmith

[![CI](https://github.com/agwlvssainokuni/mastersmith3/actions/workflows/ci.yml/badge.svg?branch=main)](https://github.com/agwlvssainokuni/mastersmith3/actions/workflows/ci.yml)
[![リリース](https://img.shields.io/github/v/release/agwlvssainokuni/mastersmith3)](https://github.com/agwlvssainokuni/mastersmith3/releases/latest)
[![ライセンス](https://img.shields.io/github/license/agwlvssainokuni/mastersmith3)](LICENSE)
[![Java](https://img.shields.io/badge/dynamic/regex?url=https%3A%2F%2Fraw.githubusercontent.com%2Fagwlvssainokuni%2Fmastersmith3%2Fmain%2Fbackend%2Fbuild.gradle.kts&search=JavaLanguageVersion%5C.of%5C%28%28%5Cd%2B%29%5C%29&replace=%241&label=java&color=blue)](backend/build.gradle.kts)

業務データの入ったデータベースにつなぎ、DSL（YAML）に書いたとおりの画面で、行を探し、見て、直すための Web アプリです。DSL は対象のデータベースから自動で作れるので、直しながら育てられます。対象のデータベースは MySQL・MariaDB・PostgreSQL です。ロールごとに、どのテーブルのどの列を見られるか、変えられるかを決められます。

仕様は `docs/spec/` に、開発の計画と記録は `docs/worklog/` にあります。設定の一覧は `docs/spec/01-platform.md` の PLT-011 です。

## 公開した WAR を使う

要るもの: Java 25、つなぐデータベース（MySQL・MariaDB・PostgreSQL）

```sh
curl -LO https://github.com/agwlvssainokuni/mastersmith3/releases/download/v0.0.1/mastersmith-0.0.1.war
curl -LO https://github.com/agwlvssainokuni/mastersmith3/releases/download/v0.0.1/mastersmith-0.0.1.war.sha256
shasum -a 256 -c mastersmith-0.0.1.war.sha256     # Linux では sha256sum -c

# 設定を書く（初めの1回だけ）。MS_TARGET_ は、業務データの入っているデータベース（例は PostgreSQL）
cat > .env <<EOF
MS_JWT_SECRET=$(openssl rand -base64 32)
MS_INITIAL_ADMIN_EMAIL=admin@example.com
MS_INITIAL_ADMIN_PASSWORD=$(openssl rand -base64 18)
MS_TARGET_TYPE=postgresql
MS_TARGET_HOST=localhost
MS_TARGET_PORT=5432
MS_TARGET_DATABASE=mydb
MS_TARGET_SCHEMA=public
MS_TARGET_USERNAME=reader
MS_TARGET_PASSWORD=reader-password
MS_TARGET_WRITE_USERNAME=writer
MS_TARGET_WRITE_PASSWORD=writer-password
EOF
chmod 600 .env

set -a; . ./.env; set +a
java -jar mastersmith-0.0.1.war
```

`http://localhost:8080` を開き、`.env` に書いてある管理者でログインします。このあとの用意は、次の「手元で試す」の 1〜3 と同じです。つなぐ先の設定は「自分のデータベースにつなぐ」に、ほかの人にも使ってもらうときの設定は「ほかの人にも使ってもらうとき」にあります。

## 手元で試す

ソースから作り、見本のデータベースにつないで動かします。

要るもの: JDK 25、Node.js 26、Docker

```sh
git submodule update --init
./gradlew :backend:bootWar                                # 画面も一緒に作る
docker compose --profile targets up -d target-postgresql  # 見本の対象DB

# 鍵と、初期管理者のパスワードを作る（初めの1回だけ）
sed -e "s|^MS_JWT_SECRET=.*|MS_JWT_SECRET=$(openssl rand -base64 32)|" \
    -e "s|^MS_INITIAL_ADMIN_PASSWORD=.*|MS_INITIAL_ADMIN_PASSWORD=$(openssl rand -base64 18)|" \
    .env.example > .env
chmod 600 .env

set -a; . ./.env; set +a
java -jar backend/build/libs/mastersmith-0.0.1.war
```

`http://localhost:8080` を開き、`.env` に書いてある管理者でログインします。内部DB（利用者・DSL・権限・監査の記録）は、起動した場所の `data/` の中に H2 のファイルとしてできます。PostgreSQL を使うときは `MS_DB_URL`・`MS_DB_USERNAME`・`MS_DB_PASSWORD` を指定します。

初めは業務の画面がありません。次の順で用意します。

1. 「DSL」で「対象DB から作る」を押し、プレビューを確かめて「適用する」
2. 「ロール」でロールを作り、「権限」で見せるテーブルと、できることを選ぶ
3. 「ロール」で、自分かグループに割り当てる

管理者も、権限のあるロールを割り当てるまで業務データは見られません。

1 の代わりに、見本に合わせて手を入れた DSL を使えます。「DSL」の「ファイルを選ぶ」で `dev/sample/postgresql.dsl.yaml`（MySQL と MariaDB は `dev/sample/mysql.dsl.yaml`）を入れて、適用します。メニューの階層・選択肢・ほかのテーブルからの選択・入力の決まりの書き方の例にもなります。

## 自分のデータベースにつなぐ

`MS_TARGET_` で始まる設定に、つなぐ先を書きます。読み取りと書き込みで、データベースの利用者を分けます。

| 設定 | 内容 |
|---|---|
| `MS_TARGET_TYPE`・`MS_TARGET_HOST`・`MS_TARGET_PORT`・`MS_TARGET_DATABASE` | 種類（`mysql`・`mariadb`・`postgresql`）と場所 |
| `MS_TARGET_SCHEMA` | 扱うスキーマ。書かなければデータベースの名前（PostgreSQL は `public`） |
| `MS_TARGET_USERNAME`・`MS_TARGET_PASSWORD` | 読むだけの利用者 |
| `MS_TARGET_WRITE_USERNAME`・`MS_TARGET_WRITE_PASSWORD` | 書き込める利用者。空にすると、業務データは読み取りだけになる |

見本の利用者と、付けてある権限は `dev/sample/` の SQL で見られます。

## DSL と権限の YAML

- DSL は「DSL」の画面から取り出し、直して入れ直せます。入れたものはまずプレビューに入り、適用するまで業務の画面は変わりません。書き方は `docs/spec/06-dsl.md` にあります。
- 権限は「権限」の画面から YAML で取り出し、別の環境へ取り込めます。書き方は `docs/spec/05-roles.md` の ROL-040 にあります。
- どちらの書式も mastersmith2 と同じです。mastersmith2 で取り出したファイルをそのまま取り込めます。内部DB は引き継げません。

## ほかの人にも使ってもらうとき

- HTTPS で開くようにしてください。ログインを保つ Cookie は、HTTPS（か `localhost`）でしか使えません。アプリの前に、TLS を受け持つ中継のサーバー（nginx など）を置きます。
- `MS_BASE_URL` に、利用者が開く URL（例 `https://ms.example.com`）を設定します。設定しないと、中継のサーバー越しでは、ログインが保てません（別のサイトからの要求とみなして断るため）。メールのリンクにも使います。
- 中継のサーバーからだけ届くようにしたうえで、`MS_FORWARD_HEADERS_STRATEGY=native` を設定します。設定しないと、ログインなどの回数の上限（1分 20 回）を、全員で1つの接続元として数えます。
- 利用者の招待と、パスワードの再設定には、メールの設定（`MS_SMTP_HOST` など）が要ります。

## 手元の道具

すべて `compose.yaml` にあり、profile で選んで起動します。ポートは手元のマシンの中にだけ開きます。

### 対象DB の見本

```sh
docker compose --profile targets up -d     # 3つとも。1つだけなら末尾に target-mysql などを付ける
```

| 種類 | ポート | `MS_TARGET_DATABASE` | `MS_TARGET_SCHEMA` |
|---|---|---|---|
| PostgreSQL | 17432 | `sample` | `sales` |
| MySQL | 17306 | `sales` | （書かない） |
| MariaDB | 17307 | `sales` | （書かない） |

利用者は、どれも読み取りが `reader` / `reader`、書き込みが `writer` / `writer` です。

### メール

```sh
docker compose --profile mail up -d     # 届いたメールは http://localhost:17080 で見る
```

`.env.example` の `MS_SMTP_HOST` などは、この Mailpit に合わせてあります。

### トレースと指標

`MS_OTLP_ENDPOINT` を設定すると、トレースと指標を OpenTelemetry（OTLP/HTTP）で送ります。設定しなければ、外へは何も送りません。手元では Grafana で見られます。

```sh
docker compose --profile observability up -d     # http://localhost:17300
```

`.env` に `MS_OTLP_ENDPOINT=http://localhost:17318` を書いて起動します。Grafana の「Explore」で Tempo を選ぶと、1つの要求が、対象DB の SQL まで1本のトレースで見えます。行の値は載りません。

| 指標 | 内容 |
|---|---|
| `http.server.requests` | API の応答時間 |
| `hikaricp.connections.*` | 対象DB と内部DB の接続プール |
| `ms.target.sql` | 対象DB の SQL の時間 |
| `ms.records.applied` | 反映した行の数（追加・変更・削除ごと） |

### コンテナ

```sh
./gradlew :backend:bootWar
docker compose --profile app up -d --build       # .env を読む。http://localhost:8083 で開く
```

内部DB はボリュームに残ります。コンテナの中からは、手元のマシンは `localhost` ではなく `host.docker.internal` です。`.env` の `MS_TARGET_HOST` と `MS_SMTP_HOST` をそう書き換えます。

## 開発

```sh
./gradlew :backend:bootRun          # バックエンド（.env を読む）
npm --prefix frontend run dev       # 画面（http://localhost:5173。/api はバックエンドへ中継する）
```

| 検査 | 内容 |
|---|---|
| `./gradlew verifyQuick` | 書式・静的検査・単体テスト・WAR の作成・秘密情報と脆弱性の検査 |
| `./gradlew verify` | 上に加えて、コンテナの本物の DB を使うテスト（Docker が要る） |
| `./gradlew e2eTest` | WAR をブラウザで操作するテスト（Docker が要る）。初めの1回だけ `npx --prefix frontend playwright install chromium` |

`verify` と `verifyQuick` には、[Gitleaks](https://github.com/gitleaks/gitleaks) と [OSV-Scanner](https://google.github.io/osv-scanner/) が要ります。

## リリース

1. `gradle.properties` の `version` と、この README の WAR の番号を、出す版（例 `1.0.0`）にする
2. 画面の版もそろえる（`npm --prefix frontend version 1.0.0 --no-git-tag-version`。`package.json` と `package-lock.json` が変わる）
3. コミットする
4. 同じ版のタグ（例 `v1.0.0`）を付けて push する

GitHub Actions がすべての検査を流し、タグと、1・2 の版（README を除く）が同じことを確かめてから、WAR と SHA-256 を GitHub Releases に添付します。食い違うか、検査に失敗すると、何も公開しません。

## ライセンス

[Apache License 2.0](LICENSE)
