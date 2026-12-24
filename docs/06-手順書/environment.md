# 環境変数

本番相当の環境では profile を付けずに起動し、環境に依存する値を環境変数で渡す。ローカルの既定値は `application-local.yml` にある。profile の設定ファイルは本番の jar に含まれない（[バックエンドのアーキテクチャ](../02-設計/backend-architecture.md)の「外部連携」）。

| profile | 使う場面 | 指定する profile |
|---------|----------|--------|
| `local` | ローカルの開発。compose のサービスに接続し、決済と物流は mock、起動のときに seed を適用する | 単独（`local`） |
| `e2e` | E2E。DB・IdP・画像のバケット・ポートを E2E 用に分離し、ローカルのデータを変えない（[テストの実行方法](running-tests.md)） | `local,e2e` |
| `stripe` | Stripe の sandbox での確認。決済サービスを Stripe にし、秘密情報を `/.local/stripe.env` から読む（[開発環境の起動](setup.md)の「Stripe で動かす」） | `local,stripe` |

## バックエンド

| 環境変数 | 内容 | 既定 |
|----------|------|------|
| `SPRING_DATASOURCE_URL`、`_USERNAME`、`_PASSWORD` | DB の接続先 | — |
| `SERVER_PORT` | 業務ポート（Spring Boot の `server.port`）。`slot.mjs run` が設定する（[開発環境の起動](setup.md)の「スロット」） | 8080（E2E は 8090） |
| `MANAGEMENT_SERVER_PORT` | 運用ポート（死活監視とメトリクス）。業務ポートと分け、外部に公開しない。業務ポートと同じ設定では、起動に失敗する | 9080（E2E は 9090） |
| `ECSITE_SECURITY_ALLOW_MANAGEMENT_ON_BUSINESS_PORT` | 運用ポートのパスを業務ポートで公開することを許可する。統合テストだけで `true` にする。本番では有効にしない | false |
| `MANAGEMENT_TRACING_EXPORT_ZIPKIN_ENABLED` | トレースの送信を有効にする | false（local と E2E は true） |
| `MANAGEMENT_TRACING_EXPORT_ZIPKIN_ENDPOINT` | 送信を有効にしたときの送信先 | `http://localhost:9411/api/v2/spans`（Spring Boot の既定） |
| `MANAGEMENT_TRACING_SAMPLING_PROBABILITY` | 記録するリクエストの割合 | 0.1 |
| `ECSITE_SECURITY_ADMIN_ISSUER_URI`、`_AUDIENCE` | 管理 API が受け付ける token の issuer（運営者の realm）と audience | 必須 |
| `ECSITE_SECURITY_STORE_ISSUER_URI`、`_AUDIENCE` | 店舗 API が受け付ける token の issuer（消費者の realm）と audience。issuer が管理 API と同じなら、起動に失敗する | 必須 |
| `ECSITE_MEDIA_STORAGE_INCOMING_BUCKET`、`_PUBLIC_BUCKET` | 画像のアップロード（非公開）・配信（公開）のバケット | 必須 |
| `ECSITE_MEDIA_STORAGE_REGION`、`_PUBLIC_BASE_URL` | バケットのリージョン、配信の基準 URL（CDN） | 必須 |
| `ECSITE_MEDIA_STORAGE_ENDPOINT`、`_PATH_STYLE_ACCESS` | S3 互換ストレージを使うときだけ（AWS では設定せず、資格情報は IAM ロール） | —、false |
| `ECSITE_MEDIA_STORAGE_ACCESS_KEY_ID`、`_SECRET_ACCESS_KEY` | ストレージの資格情報（アクセスキー ID とシークレット）。ローカル専用で、2 つを一緒に指定する。本番は空にして IAM ロールを使う | — |
| `ECSITE_MEDIA_STORAGE_UPLOAD_URL_TTL` | アップロードの署名付き URL の有効期間 | 5m |
| `ECSITE_MEDIA_STORAGE_ATTEMPT_TIMEOUT`、`_CALL_TIMEOUT` | ストレージの呼び出しのタイムアウト（1 回の試行、SDK の再試行を含めた全体） | 10s、30s |
| `ECSITE_MEDIA_CONVERTER_BASE_URL`、`_KEY`、`_SALT` | imgproxy の URL と、URL の署名鍵・ソルト（16 進。imgproxy の `IMGPROXY_KEY`・`IMGPROXY_SALT` と同じ値） | 必須 |
| `ECSITE_MEDIA_CONVERTER_QUALITY`、`_TIMEOUT` | WebP の品質、変換のタイムアウト | 82、30s |
| `ECSITE_ORDER_SHIPPING_TAX_CATEGORY_ID` | 送料に適用する税区分の ID（標準税率） | 必須 |
| `ECSITE_ORDER_SHIPPING_FEE`、`_RESERVATION_TTL` | 送料（税込、円）、引当の期限 | 1000、15m |
| `ECSITE_ORDER_PENDING_ORDER_LIMIT` | 会員ごとの支払待ちの注文の上限（件数）。1 以上 | 3 |
| `ECSITE_MEMBER_ID_CACHE_MAXIMUM_SIZE`、`_EXPIRE_AFTER_WRITE` | 会員 ID のキャッシュの件数の上限（1 以上）、有効期間 | 10000、1h |
| `ECSITE_REGION_CACHE_EXPIRE_AFTER_WRITE` | 都道府県と市区町村のキャッシュの有効期間（読み込んでから再読み込みするまで） | 24h |
| `ECSITE_STOREFRONT_SHOP_CONTACT_EMAIL` | 問い合わせ先のメールアドレス（却下された注文に表示する） | 必須 |
| `ECSITE_REPORTING_FISCAL_YEAR_START_MONTH` | 会計年度の始まりの月（1〜12）。売上の推移の四半期と年の区切りに使う | 4 |
| `ECSITE_PAYMENT_RETURN_URL` | 支払画面からの戻り先（店舗画面の注文の画面）の URL。`{orderId}` に注文 ID が入る | 必須 |
| `ECSITE_PAYMENT_MOCK_ENABLED` | 決済の mock フラグ。`true` なら mock、それ以外なら Stripe を使う。本番では有効にしない。有効にすると、起動のときに警告のログを出力する | false |
| `ECSITE_PAYMENT_DEADLINE`、`_EXPIRY_INTERVAL` | 支払の期限（注文日時からの時間）、期限切れのジョブの間隔。支払の期限は 30 分を超えると起動に失敗する | 30m、1m |
| `ECSITE_PAYMENT_AWAITING_AUTHORIZATION_WARNING` | 与信の反映を待つ支払のうち、待ち始めてからこの時間を過ぎたものの件数を、warn のログに出力する | 1h |
| `ECSITE_PAYMENT_CAPTURE_RECONCILE_DELAY` | 売上確定を求めてから、照合を始めるまでの時間。表の下の箇条の条件を満たさないと、起動に失敗する | 10m |
| `ECSITE_PAYMENT_AUTHORIZATION_VALIDITY`、`_AUTHORIZATION_WARNING` | 与信の有効期間（与信の時刻からの時間）、「期限が近い」とする期間（与信期限までの残り時間） | 7d、2d |
| `ECSITE_PAYMENT_MOCK_BASE_URL` | mock の支払画面を表示するバックエンドの URL（ブラウザーから開ける URL） | 決済の mock フラグを有効にしたら必須 |
| `STRIPE_SECRET_KEY`、`STRIPE_WEBHOOK_SECRET` | Stripe の API のシークレットキー、通知の署名鍵。Git にコミットしない。ローカルは `/.local/stripe.env`（[開発環境の起動](setup.md)の「Stripe で動かす」） | 決済の mock フラグを有効にしなければ必須 |
| `ECSITE_PAYMENT_STRIPE_CONNECT_TIMEOUT`、`_READ_TIMEOUT` | Stripe の API への接続、応答のタイムアウト（応答は 1 回の要求ごと。SDK の自動の再試行は別に数える） | 5s、20s |
| `ECSITE_SHIPPING_MOCK_ENABLED` | 物流の mock フラグ。`true` でなければ、接続していない物流サービスを使う（配送状態は進まない）。本番では有効にしない。有効にすると、起動のときに警告のログを出力する | false |
| `ECSITE_SHIPPING_OCCURRED_AT_MAX_AGE`、`ECSITE_SHIPPING_OCCURRED_AT_FUTURE_TOLERANCE` | 物流サービスが通知した発生日時について、古さの上限と未来の許容。範囲の外の通知は 400 で拒否する | 30d、5m |
| `CARRIER_WEBHOOK_SECRET` | 物流サービスの通知の署名鍵。Git にコミットしない。ローカルと統合テストでは、テスト用の値を設定ファイルに書く。物流サービスを接続していない環境でも必須 | 必須 |
| `ECSITE_NOTIFICATION_FROM` | 消費者へのメール（出荷通知メール）の送信元のアドレス | 必須 |
| `SPRING_MAIL_HOST`、`_PORT`、`_USERNAME`、`_PASSWORD` | メールを送る SMTP サーバーの接続先と認証（Spring Boot の設定）。ローカルは compose の Mailpit（`localhost:2525`。ポートは `MAILPIT_SMTP_PORT` で変える） | host は必須、port は 25 |
| `ECSITE_DB_LOCK_TIMEOUT`、`_STATEMENT_TIMEOUT`、`_IDLE_IN_TRANSACTION_TIMEOUT` | DB の接続のタイムアウト（ロック待ち、文の実行、トランザクション中のアイドル）。Spring Boot の時間の形式（`5s`、`500ms`、`1m`）。マイグレーションの接続には適用しない | 5s、30s、60s |
| `ECSITE_ASYNC_EXTERNAL_SERVICE_THREADS`、`_QUEUE_CAPACITY` | 外部サービスを呼ぶリスナーのスレッドプールの、スレッドの数とキューの上限。スレッドの数は 1 以上、キューの上限は、1 回に再発行するイベントの件数の上限（`EventResubmissionJob` の定数）より大きくする | 4、1000 |
| `ECSITE_SCHEDULING_ENABLED` | 定期ジョブを自動で実行するか | true |
| `ECSITE_SCHEDULING_EVENT_RESUBMISSION_INTERVAL`、`_MIN_AGE`、`_MAX_ATTEMPTS` | 未完了のイベントを再発行する間隔、再発行の対象にする経過時間（発行から）の下限、処理の回数（発行時の 1 回と再発行の回数）の上限。間隔と回数の上限の積は、型のクラスを読めないイベントを、止めたイベントの表に移すまでの時間にもなる（[バックエンドのアーキテクチャ](../02-設計/backend-architecture.md)の「イベントの再発行」） | 1m、5m、60 |
| `ECSITE_SCHEDULING_EVENT_CLEANUP_INTERVAL`、`_RETENTION` | 処理の済んだイベントを削除する間隔、保存期間（処理を終えた時刻から） | 1h、7d |
| `ECSITE_INVENTORY_CLEANUP_INTERVAL`、`_RETENTION`、`_BATCH_SIZE` | 期限切れの引当を削除する間隔、保存期間（期限から）、1 回に削除する件数の上限 | 1h、1d、1000 |
| `ECSITE_ORDER_CLEANUP_INTERVAL`、`_RETENTION`、`_BATCH_SIZE` | 期限切れの注文手続きを削除する間隔、保存期間（期限から）、1 回に削除する件数の上限 | 1h、1d、1000 |
| `ECSITE_CART_CLEANUP_INTERVAL`、`_RETENTION`、`_BATCH_SIZE` | 期限切れのカートを削除する間隔、保存期間（期限から）、1 回に削除する件数の上限 | 1h、0d、1000 |
| `ECSITE_MEDIA_CLEANUP_INTERVAL`、`_RETENTION`、`_BATCH_SIZE` | 仮のアセットを削除する間隔、保存期間（用意した時刻から）、1 回に削除する件数の上限（1 以上 500 以下） | 1h、1d、500 |

- `_USERNAME` などは、同じ行の 1 つ目の名前の接頭辞を省略したもの（`SPRING_DATASOURCE_USERNAME` など）。
- 時間の値は、許す範囲の外だと起動に失敗する。許す範囲は 1ms 以上（`ECSITE_MEDIA_STORAGE_UPLOAD_URL_TTL` は 1 秒以上）で、例外は次の 3 つ。
  - 保存期間（`ECSITE_*_CLEANUP_RETENTION`、`ECSITE_SCHEDULING_EVENT_CLEANUP_RETENTION`。`ECSITE_MEDIA_CLEANUP_RETENTION` を除く）と、「期限が近い」とする期間（`ECSITE_PAYMENT_AUTHORIZATION_WARNING`）は 0 以上。
  - `ECSITE_MEDIA_CLEANUP_RETENTION` は 1 分以上。理由は[メディアモジュール](../03-機能仕様/media.md)の「仮のアセットの片付け」。
  - 照合を始めるまでの時間（`ECSITE_PAYMENT_CAPTURE_RECONCILE_DELAY`）は 2 分以上。
- Stripe を使うとき、`ECSITE_PAYMENT_CAPTURE_RECONCILE_DELAY` は、売上確定の呼び出しの最長の時間に 1 分を加えた時間より長くないと起動に失敗する。最長の時間は、`ECSITE_PAYMENT_STRIPE_CONNECT_TIMEOUT` と `_READ_TIMEOUT` と、SDK の再試行から決まる（計算は `StripeConfig`）。既定の値では約 2 分 25 秒。理由：照合が、売上確定の最中の支払の、売上確定を求めた時刻を削除しないようにするため。
- `ECSITE_PAYMENT_AUTHORIZATION_WARNING` は、`ECSITE_PAYMENT_AUTHORIZATION_VALIDITY` より短くないと起動に失敗する。
- `SPRING_DATASOURCE_URL` には、パラメーター `options` を書かない。理由：URL の値が優先され、`ECSITE_DB_*_TIMEOUT` のタイムアウトが適用されなくなるため。
- マイグレーションの接続先を `SPRING_FLYWAY_URL` で別に指定するときは、URL に `logServerErrorDetail=false` を付ける。理由：付けないと、エラーのメッセージに、DB に保存されたデータが含まれる可能性があるため。
- マイグレーションの適用は [バックエンドの書き方](../05-開発規則/backend-coding.md)の「マイグレーション」。
- ログは標準出力に JSON（Elastic Common Schema）で出力される。
- 公開ネットワークへのデプロイは、その前提（[バックエンドのアーキテクチャ](../02-設計/backend-architecture.md)の「公開ネットワークへのデプロイの前提」）を決めてから行う。

## 管理画面

ビルド時に埋め込む。本番ビルドでは、`VITE_OIDC_AUTHORITY` と `VITE_OIDC_CLIENT_ID` がなければビルドに失敗する（BR-31）。既定値は開発サーバーとテストでだけ使う。

| 環境変数 | 内容 | 既定 |
|----------|------|------|
| `VITE_OIDC_AUTHORITY` | IdP（運営者の realm） | `http://localhost:8180/realms/ec-admin` |
| `VITE_OIDC_CLIENT_ID` | client ID | `ec-admin-web` |
| `ADMIN_API_PROXY_TARGET` | 開発サーバーと `vite preview` の `/api` の転送先（E2E は 8090） | `http://localhost:8080` |

## 店舗画面

| 環境変数 | 内容 | 既定 ※1 |
|----------|------|---------|
| `STORE_API_BASE_URL` | 店舗 API の接続先 ※2 | `http://localhost:8080/api/store` |
| `STORE_API_REVALIDATE_SECONDS` | API の結果をキャッシュする秒数（E2E で短くする。本番相当では設定しない） ※3 | 60 |
| `STORE_API_TIMEOUT_SECONDS` | 店舗 API の応答のタイムアウト（秒）。正の数でなければ起動に失敗する | 30 |
| `AUTH_KEYCLOAK_TIMEOUT_SECONDS` | IdP（ログイン、token の更新）の応答のタイムアウト（秒）。正の数でなければ起動に失敗する | 10 |
| `AUTH_KEYCLOAK_ISSUER` | IdP（消費者の realm） ※2 | `http://localhost:8180/realms/ec-store` |
| `AUTH_KEYCLOAK_ID`、`AUTH_KEYCLOAK_SECRET` | client ID と secret | `ec-store-web`、ローカル用の値 |
| `AUTH_SECRET` | セッションの Cookie の暗号化キー | ローカル用の値 |
| `AUTH_URL` | 店舗画面を公開する URL（origin）。ログイン・ログアウトの戻り先を生成する | `http://localhost:3000` |
| `STORE_IMAGE_ORIGIN` | 商品の画像の配信元のオリジン（スキームとホストとポート。パスは使わない）。店舗画面の CSP が画像に許す。バックエンドの `ECSITE_MEDIA_STORAGE_PUBLIC_BASE_URL` のオリジンと同じ値にする ※2 | `http://localhost:8333` |
| `STORE_MOCK_PAYMENT_ORIGIN` | mock の支払画面のオリジン。店舗画面の CSP がフォームの送信先に許す。任意で、なければ許さない。バックエンドの `ECSITE_PAYMENT_MOCK_BASE_URL` のオリジンと同じ値にする。mock を使わない環境では設定しない。`slot.mjs run` が設定する ※2 | `http://localhost:8080` |
| `STORE_COOKIE_PREFIX` | 店舗画面の Cookie（セッション、カートなど）の名前の接頭辞。英数字と `-`、`_` だけ。任意。`slot.mjs run` が設定する（[開発環境の起動](setup.md)の「スロット」） | 空 |

※1：既定値はローカルと CI 向けの値で、開発モードとテストでだけ使う。本番モードでは、`STORE_API_REVALIDATE_SECONDS`、`STORE_API_TIMEOUT_SECONDS`、`AUTH_KEYCLOAK_TIMEOUT_SECONDS`、`STORE_MOCK_PAYMENT_ORIGIN` 以外がなければ起動に失敗する（BR-31）。

※2：値があれば http か https の URL でなければ、モードによらず起動に失敗する。

※3：0 以上の整数。0 はキャッシュしない設定。小数、負の数、数でない値は起動に失敗する。
