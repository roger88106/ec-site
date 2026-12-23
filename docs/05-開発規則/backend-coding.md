# バックエンドの書き方

バックエンドのコードを書く・レビューするときに読む、今のコードで守っている書き方。構成の考え方は [バックエンドのアーキテクチャ](../02-設計/backend-architecture.md)、API の規約は [API の規約](api-conventions.md)、確認方法が「レビュー」の規則の読み方は[書き方の規則とレビュー](review.md)にある。

## 層とパッケージ

### 標準の構成

どのモジュールも、[バックエンドのアーキテクチャ](../02-設計/backend-architecture.md)の「層とパッケージ」の構成と依存の表のとおりにし、不要な層は作らない（イベントを出さないなら `event/` は不要）。どの層も config に依存せず、`application/model/` は application の `port/` に依存しない。

- **参照と更新（レベル A）**：参照の service は `application/model/` の view を返し、集約を返さない（presentation は集約を受け取らない）。画面の操作の可否は、view を作る所で集約のメソッドを呼んで view に入れる。
  - 例外：他のモジュール向けの `api/` の呼び出し元が、現在時刻や他のモジュールの値で決まる項目を使わないとき、参照の service は、参照用のリポジトリが返す保存されている値の型を返してよい。例：表示の状態によらない商品とバリアントを、商品カタログの公開の API に渡す参照。
- **外部の呼び出しの前の読み取り**：外部のサービスを呼ぶ前に集約の状態を読む処理（外部へのリクエストを作る）も参照の service に置き、リクエストの型か view を返す。呼んだ後の更新は更新の service で行う。
  - トランザクションの外で外部のサービスを呼ぶ処理は `XxxGatewayService` にまとめ、読み取りと結果の反映は参照・更新の service に委ねる。
  - ジョブとハンドラーから、外部のサービスを直接呼ばない。
  - 例外：レベル B で外部のサービスが 1 つなら、DB の操作と同じ service でよい。記録と送信を同じトランザクションで巻き戻す設計は分けない。
- **イベント**：レベル A の application はイベントを送り出さない（送り出し方はバックエンドのアーキテクチャの「モジュール間の連携」）。domain は自分のモジュールの `event/` を参照してよい。モジュールの中だけのイベントは、レベル A は集約のパッケージ、レベル B は application に置く。
  - infrastructure は、イベントを `DomainEvents` を通して送り出し、`ApplicationEventPublisher` の `publishEvent` を直接呼ばない。レベル B の application の service は直接呼んでよい。
- **公開の API**：`api/` は interface を持たない `@Component` のクラスで、view を `api/` の型に変換する。`api/` の型を `api/` の外が実装・継承せず、service は `api/` の型に依存しない。
  - `api/` は、application を通さず domain を直接呼んでよい。
  - 専用の検索の Repository が必要なとき、または計算を再利用しうるときは、application の service に委ねる。
- **転送だけのメソッド**：受け取った引数をそのまま別の層に渡すだけのメソッドは、残してよい。対象は、`api/` から service、service から Repository、腐敗防止層の実装から相手の `api/` である。これらは層の規則に従った形で、層の規則の例外ではない。
- **domain の直下**：エラーの定義と、複数の集約が使う値（商品とカテゴリが使う表示順の再採番など）を置く。値の型は、集約の項目でなくても、その集約の `vo/` に置く（例：order の `BuyerProfile`、`Gender`）。
  - `vo/` の型が持つ列挙も `vo/` に置く。理由：集約のパッケージに置くと、`vo/` と集約のパッケージが循環するため。
  - 1 つの型の中だけで使う列挙は、その型の入れ子にする。
  - `vo/` のない小さい集約は、値の型を集約のパッケージに置いてよい。
  - entity は、パッケージを分けず、集約の直下に package-private で置く（[バックエンドのアーキテクチャ](../02-設計/backend-architecture.md)の「層とパッケージ」）。
- **認証の情報の取り出し**：`CurrentToken`、`CurrentMember`、`CurrentOperator`、`CurrentMemberIds` を使えるのは、presentation 層と `common.security` だけにする。application 以降へは取り出した値（会員の ID など）を引数で渡し、Spring Security の型を公開しない。例外は次の表で、増やすときは表に理由を書く。

| 呼び出し元 | 置き場所 | 例外の理由 |
|------------|----------|------------|
| `CurrentMemberIds` | `member/api/` | 他のモジュールの presentation 層に会員の ID を渡す公開の API。呼び出し元は presentation 層に限る ※1 |
| `MeController` | `config/security/` | モジュールに属さず、役割が presentation 層と同じエンドポイント（「生成した interface を実装する」） |

- **jOOQ の置き場所**：jOOQ（`org.jooq` と、生成したコード `com.ecsite.jooq`）を使えるのは、モジュールの `infrastructure/persistence/` だけにする。モジュールの外の共通の設定（`config/event/EventPublicationRecords`）は `SchemaOwnershipTest` が見る。例外は次の表で、増やすときは表に理由を書く。

| クラス | 置き場所 | 例外の理由 |
|--------|----------|------------|
| `MockShipmentQuery` | `shipping/infrastructure/mock/` | mock の物流の画面だけが使う問い合わせ。`persistence/` に置くと、本番で使うクラスと区別しにくくなる |

`TokenAccessTest` と `SchemaOwnershipTest` が 2 つの表を読むので、表の書式を変えない。1 列目と 2 列目は、バッククォートで囲んだ 1 つの名前にし、理由の列は空にしない。2 列目は、`com.ecsite.` と `module.` を除いたパッケージの名前を `/` で区切り、末尾に `/` を付ける。

※1：会員の ID を読むだけのために、腐敗防止層の port と実装の組をモジュールごとに作らないため。presentation 層に限るのは、他のモジュールの `api/` の規則だけでは、application 層が directory を経てリクエストの会員 ID を得る形を防げないため。

理由：どのモジュールでも同じ場所に同じものを見つけられ、集約と永続化の形を変えても presentation と公開の API が変わらないようにするため。

確認方法：

- 層の間の依存：依存の表の組と表にない依存、`api/` の interface と外からの実装・継承、domain のパッケージの循環は自動（ArchUnit）。presentation が依存する domain をエラーの定義と値の型に限ることはレビュー（集約に依存しないことは次の行で自動）
- 参照の service が返す型：presentation が集約に依存しないことは自動（ArchUnit）、外部の呼び出しの前の読み取りの置き場所はレビュー
- 公開の API：`api/` が application を通すか domain を直接呼ぶかの選び方はレビュー。依存の向き（application が `api` に、`api/` と `event/` が application の `port/` に依存しないこと）は自動（`LayerDependencyTest`）
- 転送だけのメソッド：転送だけのメソッドを理由に層を飛ばしていないことはレビュー
- `vo/` の型と entity の置き場所：レビュー
- イベントの置き場所と送り出し：レベル A の application が送り出さないことは自動（ArchUnit）。infrastructure が `publishEvent` を直接呼ばないことは自動（`EventPublishingTest`）。置き場所はレビュー
- application の `port/` と共通コード・設定への依存：自動（ArchUnit）
- 認証の情報の取り出しと jOOQ の置き場所：使う場所を限ることと、検査の例外の一覧が 2 つの表と一致すること（クラスの名前と置き場所）は自動（`TokenAccessTest`、`SchemaOwnershipTest`）。理由の列の妥当性はレビュー

### 参照用のリポジトリは後から埋める項目のない型を返す

- 参照用のリポジトリ（`XxxQueryRepository`）が返す型（保存されている値の型）の項目は、全てリポジトリで決める。DB の値と、リポジトリが SQL や変換で決める値（店舗の一覧の税込価格、画像の URL）である。後から埋める null の項目を持たせない。
- 参照の service が後で加える項目（今できる操作など）は、リポジトリの型に持たせず、service が view を作るときに加える。

理由：null が「値がない」のか「まだ計算していない」のかを、型で区別できないため。

確認方法：レビュー

### モジュールの外に出すのは `api/` と `event/` だけ

他のモジュールから使う型は `api/`（同期の呼び出し）と `event/`（イベント）に置く。

理由：モジュールの中を、他のモジュールに影響なく変えられるようにするため。

確認方法：自動（ModulithTest）

### 他のモジュールは腐敗防止層で包む

- 他のモジュールの `api/` は、port（`<相手>Directory` の interface と、相手の情報を変換して持つ自分の型）を通して使い、相手の型を内部で使わない。port は使う層の `port/` に、実装（`<相手>ApiDirectory`。public にしない）は `infrastructure/directory/` に置く。
- 他のモジュールの `api/` を使うのは `infrastructure/directory/` だけにする。例外は、presentation から使う `member.api.CurrentMemberIds`（「標準の構成」の表）。
- モジュールの直下に、クラスが 1 つだけのパッケージ（`<相手>dir` など）を作らない。
- 列挙を別の列挙に変換するとき（相手の型と自分の型、ドメインとイベント、ドメインと生成したモデル）は、次のとおりにする。
  - 定数の名前の集合が同じ列挙の間は、共通の変換のメソッド（`EnumConversion.byName`）で、名前で変換してよい。
  - 名前が違う、または 1 対 1 でない変換は、`switch` 式で値ごとに書く。
  - どちらも、列挙の変換に `name()` を渡す書き方（`valueOf(x.name())`・`fromValue(x.name())`・`Enum.valueOf(型, x.name())`）を直接書かない（共通の変換のメソッドの中だけで使う）。
  - 変換元と変換先の列挙の組ごとに、全ての値を変換できることを単体テストで確認する（名前で変換する組も、`switch` 式の組も）。
  - ドメインの列挙からイベントの列挙への変換は、ドメインの列挙のメソッドに置く。
  - 変換先が domain から依存できない型なら、変換する側に置く。
- モジュールの間とレイヤーの間で、列挙を名前の文字列で受け渡さない（command・query・view・api の型は列挙で持つ）。名前の文字列から列挙にするのは、ドメインの中、共通の変換のメソッド（上の箇条）、外から来る文字列を読む場所（DB の文字列を読む `infrastructure/persistence/` と、HTTP のクエリの文字列を読む `WebMvcConfig` の変換）だけにする。

理由：相手の変更の影響を実装の 1 か所に限り、列挙に値を追加したときの変換の書き忘れを検出できるようにするため。

確認方法：置き場所、`api` を使うのが `infrastructure/directory/` だけであること（許可の一覧の 1 件を除く）、実装が public でないことは自動（ArchUnit）。変換の書き忘れは、`switch` 式なら自動（コンパイル）、名前の変換なら組ごとの単体テスト。全ての組に、全ての値を変換できることの単体テストがあることと、名前で変換する組の定数の名前の集合が同じことはレビュー。列挙の変換の置き場所はレビュー。名前の文字列からの `valueOf`・`fromValue`・`Enum.valueOf(Class, String)` は、上の箇条で許す場所を除いて自動（ArchUnit）。`name()` を渡す書き方は、共通の変換のメソッドを除いて自動（`scripts/ci/java/java-rules.mjs`）。port と実装の分け方はレビュー

### パッケージの大きさ

1 つのパッケージの直下の `.java` は 10 を目安、20 を上限にする（`package-info.java`、テスト、生成したコード（OpenAPI と jOOQ）は数えない）。目安を超えて分けないときは、下の表に理由を書く。

| パッケージ | 分けない理由 |
|------------|--------------|
| `catalog.infrastructure.persistence` | jOOQ の Repository と、それだけが使う package-private のクラス。分けるとクラスを公開しなければならない |
| `common.model.id` | モジュールをまたぐ識別子の型。1 種類に 1 つの record で、分けても役割のまとまりができない |
| `config.security` | 認証と認可の設定。組み立てられるクラスは package-private で、分けるとクラスを公開しなければならない |

`PackageSizeTest` が表を読むので、表の書式を変えない。1 列目は、バッククォートで囲んだパッケージ名（`com.ecsite.` と `module.` を除く）にする。見出しの名前を変えるときは、`PACKAGE_SIZE_TITLE` も修正する。

理由：直下のクラスが増えたら、クラスのまとまりで分け、パッケージから役割を読み取れるようにするため。

確認方法：上限は自動（ArchUnit）。目安を超えるパッケージの一覧を「パッケージの大きさ」の表と照合することは自動（`PackageSizeTest`）。表の「分けない理由」の妥当性はレビュー

### 共通の型

- 共通コード（`common/`）には、2 つ以上のモジュールが使うものと、横断の仕組み（エラーの応答・ログ・入力の検証のメッセージ・認証の情報の取り出し）だけを置く。1 つのモジュールだけが使うものは、そのモジュールに置く。
- モジュールに共通の型は `common/model/` に置く（集約の基底は `base/`、値は `value/`）。共通の値にするのは、2 つ以上のモジュールで使い、規則（範囲、丸め、比べ方）を持つものだけにする。
- 例外：2 つ以上のモジュールが使う識別子の型は、規則を持たなくても `common/model/id/` に置く（「識別子の型」）。
- 金額は、モジュールの内部と公開の型（`api/` の record、command、view）で `Money` を使う。整数で持つのは presentation、infrastructure（DB）、設定の値の型だけで、設定の値の金額は使う所で `Money` にする。
- 金額の掛け算・割り算は、`Money` の操作と税の計算（`TaxCalculator`）の中だけで行い、端数の扱い（切り捨てなど）をメソッドで明示する。例外は商品の一覧の税込価格の絞り込みと並べ替えで、`catalog.infrastructure.persistence.PriceInclTaxField` が SQL で計算する ※2。

※2：税区分ごとに税率が違って税抜と税込の順が一致せず、一覧は DB で `LIMIT`・`OFFSET` を使ってページングするため。`TaxCalculator` と同じ結果になることを、端数の境界値を含めて `PriceInclTaxFieldTest` で確認する。

理由：同じ規則（金額の端数の扱いなど）を 1 か所に置きつつ、共通の型を増やしすぎてモジュールが互いに依存しないようにするため。

確認方法：金額は自動（ArchUnit）、置き場所と基準、金額の計算はレビュー

### 識別子の型

- 集約と entity の識別子は、種類ごとの識別子の型（`XxxId`）にする。`XxxId` は UUID を 1 つ持つ record（`XxxId(@NonNull UUID value)`）にし、共通の interface `EntityId`（`common/model/base/`。jMolecules の `Identifier` を継承し、`UUID value()` を持つ）を実装する。
- `toString()` を上書きし、UUID の文字列を返す（メッセージ、ログ、ファイルのキーなどで文字列に連結したときに、UUID の文字列のままにするため）。
- 2 つ以上のモジュールが使う型は `common/model/id/` に、1 つのモジュールだけが使う型は、そのモジュールの domain に置く。
- domain・application・`api/`・`event/`・共通のモデル（`common/model/`）の項目・引数・戻り値には、識別子の型を使い、UUID を使わない。UUID を使うのは、presentation、infrastructure、共通のクラス（`AdvisoryLocks`、`CreatedResponses`）だけにする。共通のクラスは UUID のまま使い、呼ぶ側が `id.value()` を渡す。例外は次の表のとおり。

| 対象 | 扱い |
|------|------|
| イベント ID（`eventId`） | UUID のまま |
| 受け取ったイベントの ID の写しを持つ記録（項目 `eventId` を持つクラス。例：レポートの状態の履歴） | イベント ID の写しを UUID のまま持つ |
| 設定の型（`@ConfigurationProperties` を付けた record） | UUID のまま持ち、使う側で識別子の型に変換する |
| ドメインの型を持たない DB の行の ID（在庫の引当の行、送信したメールの行） | 識別子の型を作らず、infrastructure の中で UUID のまま扱う |

- 設定の型で UUID のまま持つのは、設定の値が環境変数の文字列から作られ、presentation と同じく外から入る値の境界であるため。文字列から識別子の型に変換する仕組み（Converter）は加えない（使う所が少なく、加える型と設定が増えるため）。
- DB：jOOQ が生成するコードは UUID のままにし、リポジトリで変換する（`id.value()`、`new XxxId(uuid)`）。識別子の一覧を UUID の一覧にするときは、`EntityIds.toUuids(ids)` を使う。
- JSON：共通の Jackson のモジュール（`EntityIdModule`）が、識別子の型を UUID の文字列にシリアライズし、そこからデシリアライズする。読むのは 36 文字の UUID の形（16 進数の 8・4・4・4・12 桁をハイフンで区切った形。英字は大文字と小文字の両方）だけである。domain の型に Jackson の注釈を付けない。
- API：生成した API の型は UUID のままにし、presentation で変換する。
- 他のモジュールとの間（腐敗防止層、`api/`、`event/`）は、識別子の型のまま渡す。
- 生成した API の型の null を取りうる ID（`JsonNullable`）は、`orElse(null)` で取り出し、null でないときだけ識別子の型にする（`map` は null を明示した値にも関数を適用し、例外になるため）。

理由：引数の順や種類を取り違えたときにコンパイルで検出でき、API・DB・イベントの記録の JSON の形を変えないため。JSON の変換を共通のモジュールに置くのは、既に記録したイベントを、そのまま読めるようにするため。

確認方法：

- UUID を使う場所（例外を含む）：自動（ArchUnit。`IdentifierTypeTest`）
- `toString()`：自動（`EntityIdStringTest`）
- JSON の書き出しと、読み込みで受け付ける形の制限：自動（`EntityIdModuleTest`）
- イベントの記録の JSON の形：自動（`EventRecordJsonTest`。Spring Modulith のシリアライザー経由）
- 置き場所、DB と API の変換の場所、一覧の変換、null を取りうる ID の変換：レビュー

## API の実装

### 生成した interface を実装する

Controller は OpenAPI から生成した interface（`XxxApi`）を実装し、`@RequestMapping` を書かない。`@RestController` は presentation だけに付ける。例外は次の 2 つ。

- [API の規約](api-conventions.md)の「OpenAPI の外のエンドポイント」（決済・物流の通知、mock の画面）：そのサービスの型と一緒に `infrastructure` に置き、`@Controller` と `ResponseEntity` で書く（[決済の設計](../02-設計/payment.md)、[出荷の設計](../02-設計/shipping.md)）。
- ログインした人の情報を返す `MeController`：どのモジュールにも属さず、認可の設定と同じ権限の変換（`PermissionConverter`）を使うので、`config/security/` に置く。

理由：契約（`api/openapi/`）を正本にし、実装とずれないようにするため。

確認方法：`@RestController` の置き場所は自動（ArchUnit）、実装は自動（コンパイル）、契約にない endpoint はレビュー

### 応答への変換は手動で書く

- 変換はモジュールごとの mapper（`XxxMapper`）に手動で書き、変換のライブラリーは使わない。
- 生成したモデルは、引数なしのコンストラクターと項目名のメソッドで組み立て（`new OrderLine().productCode(...)`）、位置で並べるコンストラクターは使わない。項目が 1 つの型（作成した ID など）も同じ。
- 作成の応答（201、Location、作成した ID）は `common/presentation` の共通の補助で作る。`Location` の形は [API の規約](api-conventions.md)の「HTTP メソッド」。
- 入れ子の型（明細、金額、住所など）は型ごとに private メソッドに分け、上位のメソッドには項目の並びだけを残す。自分で定義した record は、引数が多ければ 1 行に 1 つ書く。

理由：項目の取り違えを防ぎ、変換を読みやすくするため。

確認方法：生成したモデルの組み立ては自動（ArchUnit）、他はレビュー

## 入力の検証とエラー

### 形の検証は presentation、業務の規則は domain

- 長さ・必須・形式は OpenAPI の制約（生成した Bean Validation）で、業務の規則（重複、状態、期間の前後など）は domain で確認する。
- リクエストの数値の項目には範囲（`minimum` と `maximum` の両方）、文字の項目には長さ（`maxLength`）か形式（`pattern`・`format`・`enum`）を書く。上限を書かないのは計算に使わない項目（楽観ロックのバージョン、ページ番号、絞り込みの値など）だけで、契約のテストの一覧に理由を書く。理由：上限のない数値を計算に使うと、桁あふれや DB の範囲の超過で 500 になるため。
- 同じ項目の契約の制約、ドメインの上限の定数、DB の列の長さは一致させる。項目を追加したら、`OpenApiRequestConstraintTest` と `FieldConstraintContractTest` の表にも追加する。
- 文字の長さは、契約の制約（`maxLength`。一覧の各要素の文字列にも適用する）もドメインの判定も、code point で数える。契約の制約は、共通の検証の実装（`common/validation/CodePointSizeValidator`）が数える。
- ドメインの文字の項目の判定（空白だけでないか、code point で数えた長さが上限以内か）は `BoundedText` で行い、各ドメインは上限とエラーの種類だけを持つ。
- リクエストの一覧（本文・クエリーとも）の要素が null のときは、生成の設定（openapi-generator の `additionalItemsAnnotations`）で拒否し、入力の検証のエラー（400）にする。要素に null を許す一覧は、契約で `items` に `nullable: true` と書く（例：店舗 API の注文手続きの開始で、確認した注文の ID の一覧）。

理由：契約に書ける検証は契約に、業務の規則は 1 か所に置くため。数え方が契約とドメインで違うと、同じ上限でも判定が食い違うため。Controller ごとに要素の null を検査すると、追加した一覧で検査が漏れるため。

確認方法：

- 長さの一致：自動（`OpenApiRequestConstraintTest`、`FieldConstraintContractTest`）
- code point の数え方：自動（`CodePointSizeValidatorTest`）
- 一覧の要素の null：自動（一覧を受ける各 API の統合テストにある、要素が null の場合のテスト）。要素に null を許す一覧が妥当かどうかはレビュー
- 判定の重複：レビュー

### 不変条件はコンストラクターで検査する

- 値オブジェクト・entity・集約ルートの不変条件は、作るときと復元するときに共通のコンストラクターで検査する。
- ファクトリーメソッドに残すのは、コンストラクターを呼ぶ前の前処理（正規化、計算、解析）と、作り方によって違う規則だけにする。例：在庫の調整の「運営者は注文に由来する理由を選べない」「理由が『その他』ならメモが必須」は、運営者の調整だけの規則なので、ファクトリーメソッドに残す。
- 復元で不変条件に違反したときは、復元のエラーにする（復元の処理を `RestoreGuard.restore` の中で行う）。例外のメッセージとログに DB の値を含めない。

理由：ファクトリーメソッドだけで検査すると、公開のコンストラクターから検査を通らないインスタンスを作れ、DB の値が条件に違反していても読み込みで検出できないため。

確認方法：レビュー

### エラーは `XxxErrorCode` と `BusinessException`

- 業務のエラーは、モジュールごとの `XxxErrorCode`（`ErrorCodeProvider` の enum）で表し、`BusinessException.of(...)` で投げる。定数は種類（`ErrorType`）と、いつ起きるかの Javadoc を持つ。
- メッセージのキーは `ecsite.<モジュール>.<定数の名前の小文字>`、文は `messages.properties` に置く（例：`TOO_MANY_CART_ITEMS` → `ecsite.cart.too_many_cart_items`）。
- 文に上限などの値を入れるときは、数字を書かず名前で差し込み（`{max} 品目までです`）、値はドメインの定数から渡す。
- レスポンスへの変換は `GlobalExceptionHandler` だけが行う。

理由：フロントが `errorCode` で分岐でき、画面の日本語を 1 か所で管理し、規則の値が変わっても文が取り残されないようにするため。

確認方法：自動（メッセージのテスト `MessageContractTest`。文に 2 以上の数字がないことも確認する）

### 想定外の例外のメッセージ

想定外の分岐で投げる例外（`SystemException`）のメッセージに、利用者を指す ID（IdP の subject、会員の ID、メールアドレスなど）を入れない。原因の例外があれば、cause として渡す。

理由：ログに利用者の情報が出ないようにし、原因をたどれるようにするため。

確認方法：レビュー

### 入力の検証のメッセージ

入力の検証の文は、フレームワークの既定の文（JVM のロケールで言語が変わる）を使わず、`messages.properties` の `ecsite.validation.<種類>`（`notnull`、`size`、`min` など。対応のない種類は `ecsite.validation.invalid`）から取る。上限・下限は `{max}`、`{min}`、`{value}` で差し込む。

形の検証の誤りに対応する業務のエラーがある項目は、リクエストの本文の項目のパス（`shippingAddress.postalCode` など）ごとに、形の検証の文を業務のエラーのコードへ対応づけられる。対応があれば、そのコードの文と、ドメインの定数から差し込む値を使う。対応の表は、そのモジュールの presentation に `ValidationErrorMapping` を実装した bean として置く。モジュールの間で同じパスを対応づけると、起動で失敗する。

理由：どの環境でも同じ日本語を返し、形の検証と業務の検証のどちらで見つかっても同じ文を返すため。

確認方法：自動（検証のメッセージのテスト）

### メッセージの文言の書き方

対象は `messages.properties` の、画面に表示される文言である。メールの件名と本文（`ecsite.notification.*`）は含めない。

- 規則 1：条件を示して修正を求める文言は、「<項目>は<条件>にしてください。」で終える。「〜で入力してください」「〜で指定してください」は使わない。
- 規則 2：値がないことを伝える文言は、「<項目>を入力してください。」で終える。選ぶ項目は「選んでください」、件数や対象を指定させる項目は「指定してください」とする。
- 規則 3：「<条件>にしてください」で示す上限は、文字数・件数・個数は「以内」、数値は「以下」で書く（小数の桁は「小数第 n 位まで」）。上限を知らせる文言（「〜までです」「〜まで登録できます」）は「まで」で書く。範囲を「1〜{max}」「{min}〜{max}」の形で示す文言は、その形のままでよい（「以内」「以下」を付けない）。
- 規則 4：同じことを指す語をそろえる。「形」でなく「形式」を使う。内容や状態の確認を求める文言は、「確認してください」「確認して」と書く。文書で使わない語の一覧（`scripts/ci/ja/ja-text.json`）が「確認する」への言い換えを求める語は使わない。
- 規則 5：社内用語（「C 側」「B 側」など）は使わず、画面上の呼び名（「店舗」「管理画面」）で書く。
- 規則 6：漢字とかなの書き分けは、[文書の書き方](writing.md)の「用語の選び方」に従う（「すべて」でなく「全て」）。

理由：同じ種類の誤りを同じ書き方で伝えるため。入力の検証の文言（`ecsite.validation.*`）が「形式」を使っており、同じことを指す語をそろえるため。運営者の画面と消費者の画面に表示される文言に、消費者と運営者が知らない社内用語を出さないため。

確認方法：

- 規則 1・4・5 の言い回しのうち、テストが検査するもの（「で入力してください」「で指定してください」「形が」、言い換えを求める語、「C 側」「B 側」）：自動（`MessageContractTest`）
- 規則 2・3・6 と、テストが検査しない言い回し（ほかの社内用語など）：レビュー

### DB の制約の違反は業務のエラーに変えるか、重複を吸収する

DB の制約でしか守れない規則（一意性など）の違反は、リポジトリが次のどちらかで扱う。

| 重複のとき | 扱い方 |
|------------|--------|
| 業務のエラーにする（同じ品番の登録など） | `ConstraintViolationTranslator` で業務のエラーに変える。制約名とエラーの対応は、各リポジトリの `CONSTRAINTS` に置く |
| 吸収する（同じ通知の受け取り、同じメールの送信の記録など、冪等にする）か、同じトランザクションで処理を続ける | 重複を無視する挿入（`ON CONFLICT DO NOTHING`）にし、挿入したかを真偽値で返す。呼び出し元が真偽値で分ける |
| 作るか、既存の ID を得る（会員、会員のカートなど） | `ON CONFLICT (一意の列) DO UPDATE SET 一意の列 = excluded.一意の列 RETURNING id` の 1 文にし ※3、他の列は書き換えない。衝突したときは、既存の行をトランザクションの終わりまでロックする |

制約違反の例外の型は、PostgreSQL の `PSQLException`、Spring の `DataIntegrityViolationException` と `DuplicateKeyException`、jOOQ の `IntegrityConstraintViolationException`。本番のクラスでは、`common.persistence` だけがこれらの型を使える。統合テストは、これらの型で制約違反を確認してよい。

理由：制約の違反を 500 にせず、違反でトランザクション全体を失敗させる PostgreSQL でも処理を続けられるようにするため。

※3：`DO NOTHING` では衝突したときに行が返らず、挿入の後に再取得すると、同時の挿入と削除で見つからないことがあるため（#462）。

確認方法：

- 制約違反の例外の型の使用：自動（`ConstraintViolationExceptionTest`）。上位の例外（`DataAccessException`）を受けて制約違反を見分ける次の 2 つの書き方は、検査で検出できないのでレビュー。(1) SQLState の値で見分ける。(2) 例外の型ごとの `switch` で見分ける
- 扱い方：リポジトリの統合テストは自動、選び方はレビュー

### DB の競合はエラーの入口で応答に変える

DB の競合（PostgreSQL のデッドロック、ロック取得の失敗）は、共通の例外ハンドラー（`GlobalExceptionHandler`）が応答に変える。リポジトリと service では捕捉して変換しない。

| 競合 | 応答 |
|------|------|
| デッドロック | 409（`CONCURRENT_MODIFICATION`） |
| ロック取得の失敗（ロック待ちのタイムアウトを含む） | 503（`RESOURCE_BUSY`） |

- 直列化の失敗は、分離レベルが Read Committed である間は起きないので扱わない。
- 文の実行のタイムアウトと、トランザクション中のアイドルのタイムアウトによる接続の切断は、競合にせず、想定外のエラー（500）にする。
- 外部のサービスが呼ぶ通知のエンドポイントは、DB の競合も想定外のエラー（500）にする（[API の規約](api-conventions.md)の「OpenAPI の外のエンドポイント」）。

理由：入口で変えると、リポジトリを通らない読み込みも、書き込みと同じ判定になり、操作によって応答が変わらないため。

確認方法：

- ハンドラーが変える（通知のエンドポイントの 500 を含む）：自動（統合テスト `DbConflictResponseTest`）
- リポジトリと service で捕捉して変換しない：レビュー

### 更新の競合は `version`

契約の形は [API の規約](api-conventions.md)の「HTTP メソッド」にある。同時に編集されうる集約の更新は、`version` が合わなければ `CONCURRENT_MODIFICATION` を投げる。

理由：他の利用者の変更を、通知なしに上書きしないため。

確認方法：自動（API の統合テスト）

### 状態を変えたかを返し、変えたときだけ保存する

- 集約の状態を変える操作のうち、状態によって何も変えないことがある操作（例：申請中の注文へのキャンセルの申請）は、変えたかを真偽値で返す。
- service は、その操作が真を返したときだけ保存する。
- 運営者の編集のように、値を指定して変える操作は対象にしない（同じ値でも保存してよい）。

理由：何も変えない操作の後に保存すると、楽観ロックのバージョンと更新日時だけが進む。重ねて届いた通知や再実行で、変わっていない集約を更新したことになるため。

確認方法：レビュー

## トランザクションと時刻

### トランザクションは application

- `@Transactional` は application の service に付け、参照だけなら `readOnly = true` にする。api と presentation には付けない。
  - 参照だけか更新だけの service（`XxxQueryService`、`XxxCommandService`）は、クラスに付ける。ただし、DB を使わない参照の service（設定の値だけを返すもの）は付けず、参照の service のうち DB を使わないメソッドには `Propagation.NOT_SUPPORTED` を付ける（不要な DB の接続を確保しないため）。
  - 外部の呼び出しの service（`XxxGatewayService`）は、クラスに付けない（下の、外部サービスの箇条）。
  - 読み書きが混ざるレベル B の service（`XxxService`）は、メソッドに付ける。
- 例外は、別のトランザクションが必要な infrastructure のもの（呼び出し元と別に確定させる記録など）で、付けた所に理由を書く。
- 外部サービス（決済・画像の変換・ファイル保存・物流・メールなど）は、トランザクションの外で、タイムアウトを設定して呼ぶ（BR-40）。呼ぶ前の読み取りと呼んだ後の更新は、それぞれのトランザクションにし、`XxxGatewayService` でまとめる（「標準の構成」）。イベントのリスナーで呼ぶときは、下の「外部サービスを呼ぶリスナーは `@ExternalServiceListener`」に従い、トランザクションなし（`propagation = Propagation.NOT_SUPPORTED`）にする。
- 外で呼べないものは、呼ぶ所と設計書に理由を書く（出荷のメール：[通知モジュール](../03-機能仕様/notification.md)）。
- モジュールの公開の API（`api/`）が呼ぶ service のメソッドは、トランザクションの前提を伝播の指定で守る。外部サービスを呼ぶメソッドは `Propagation.NEVER`、呼んだ側の更新と一緒に確定しないと整合しない書き込みは `Propagation.MANDATORY` にする。
  - 参照だけのメソッドと、DB も外部サービスも使わないメソッドには、伝播を指定しない。単独でも整合する書き込み（呼んだ側のトランザクションがあれば加わり、なければ自分で始める）は、既定の伝播のままにする。
  - `api/` と service のメソッドの Javadoc に、前提を決まった文で書く。`MANDATORY` は「呼んだ側のトランザクションに加わる（トランザクションの外から呼ぶと例外）。」、`NEVER` は「トランザクションの外で呼ぶ（トランザクションの中から呼ぶと例外）。」。伝播を指定しないメソッドには、トランザクションの文を書かない。

理由：1 つの操作を 1 つのトランザクションにして境界を層で決め、外部サービスを待つ間に DB の接続を持って接続が尽きないようにするため。公開の API の誤った呼び方を、実行時の例外にするため。

確認方法：自動（ArchUnit）、統合テスト（公開の API の伝播）、レビュー（infrastructure の例外の理由、外部サービスの呼び出し、伝播の基準の適用）

### 外部サービスを呼ぶリスナーは `@ExternalServiceListener`

イベントのリスナーのアノテーションは、次の表で選ぶ。

| 場面 | アノテーション | 動き方 |
|------|----------------|--------|
| 非同期で、外部サービスを呼ぶ | `@ExternalServiceListener` | 発行した側のコミットの後に、専用のスレッドプールで動く |
| 非同期で、外部サービスを呼ばない | `@ApplicationModuleListener` | 発行した側のコミットの後に、既定のスレッドプールで動く |
| 同期で受ける | `@EventListener` | 発行した側のトランザクションの中で動き、失敗すると発行した側も巻き戻る |

同期で受けるのは、発行した側と同じコミットに入れないと整合しないときだけ。今あるのは、在庫モジュールがバリアントの登録を受けて在庫を作る 1 か所である。

理由：外部サービスが遅いとき、専用のスレッドプールだけが埋まり、外部を呼ばないリスナーは待たされないため。

確認方法：

- 既存のリスナー：自動（統合テスト `ListenerExecutorTest`。外部サービスを呼ぶリスナーが専用のスレッドプールで、それ以外が既定のスレッドプールで動くことを、テストの一覧と照合する）
- 新しいリスナーのアノテーションの選び方（同期で受けるかの判断を含む）：レビュー

### 現在時刻は `Clock` から

現在時刻は注入した `Clock` から取り（`Instant.now()` を直接呼ばない）、domain には `Instant` を引数で渡す。統合テストは `TestClockConfig` で時計を固定する。

理由：テストで時刻を固定し、時刻で切り替わるデータを確認するため。

確認方法：自動（ArchUnit）

### 識別子は型のメソッドで作り、乱数は注入する

- 新しい識別子は、識別子の型の static メソッド `newId()` で作る（`XxxId.newId()`。「識別子の型」）。`newId()` は、本番のコードで新しく作る型だけに置く。
- domain のクラスは `newId()` を呼ばず、識別子を引数で受け取る（時刻の `Instant` と同じ）。
- `UUID.randomUUID()` を直接呼んでよいのは、識別子の型の `newId()`、イベント ID を作る `DomainEvent.newEventId()`、識別子の型を持たない値を作る次の表のクラスだけ。

| 値 | クラス |
|----|--------|
| トレース ID | `TraceIdResolver` |
| 在庫の引当の行 | `JooqStockReservationRepository` |
| 送信したメールの行 | `JooqSentMailRepository` |
| 画像のファイル名 | `MediaService` |
| mock の支払画面の ID | `MockPaymentGateway` |

- 乱数は、注入した `RandomGenerator` の Bean（`RandomConfig` が `SecureRandom` で作る）を使い、乱数の生成器を直接作る・得る呼び出しを書かない。書いてよい場所は `RandomConfig` だけである（中のラムダを含み、内部クラス・匿名クラスを含まない）。対象は次の 3 つで、呼び出しだけでなく、メソッド参照とコンストラクター参照も含む。
  - 乱数の型のコンストラクター（`new SecureRandom()`）。乱数の型は、`RandomGenerator` を実装する型で、アプリで定義した型を含む
  - 戻り値が乱数の型である、標準のライブラリのメソッド（`ThreadLocalRandom.current()`）
  - 乱数の値を得ることだけが目的の、標準の static メソッド（`Math.random()`）

理由：識別子の作り方を 1 つにし、domain のテストで識別子を引数で固定できるようにするため。乱数に左右される処理（注文番号の衝突など）を、固定した値で確認するため。

確認方法：

- `UUID.randomUUID()` を許可した場所だけで直接呼ぶこと、domain のクラスが `newId()` を呼ばないこと、乱数の生成器を直接作る・得る呼び出しがないこと：自動（ArchUnit。`IdGenerationTest`）
- `newId()` を、本番のコードで新しく作る型だけに置くこと：レビュー
- 表のクラスで `new XxxId(UUID.randomUUID())` と書かないこと（許可はクラスの単位で、検査では見つからないため）：レビュー
- リフレクションなどによる意図的な回避がないこと：レビュー

### ローカルキャッシュには期限を付ける

- Caffeine のキャッシュを作るときは、期限を条件なしで指定する。認める指定は `expireAfterWrite`、`expireAfterAccess`、`expireAfter`。
- キャッシュは 1 つのメソッド（コンストラクターを含む）の中で作り、期限もそこで指定する。ビルダーを別のメソッドに渡して期限を指定する書き方は、検査で違反になる。
- `refreshAfterWrite` だけでは、期限の指定にならない（要素を消さず、読まれたときに再読み込みするだけのため）。期限と一緒に使ってよい。
- 設定の文字列から作る `Caffeine.from` は使わない（期限の有無を検査できないため）。
- Caffeine を使わない自前のキャッシュも、期限を持たせる。

どのデータをキャッシュしてよいかは、[バックエンドのアーキテクチャ](../02-設計/backend-architecture.md)の「水平スケール」に従う。

理由：期限がないと、他のインスタンスで更新された値や削除された値を、インスタンスが止まるまで返し続けるため（ローカルキャッシュはインスタンスごとにあり、他のインスタンスの更新を受け取らない）。

確認方法：Caffeine のキャッシュの期限の指定は自動（ArchUnit。`CacheExpiryTest`）。条件によって期限の指定を省く書き方がないこと、Caffeine を使わないキャッシュの期限、期限の値がデータの性質に合う長さかはレビュー

## 命名と書き方

### Lombok は main だけ

getter・コンストラクターの注入などの定型コードは、main では Lombok で書く。テストのソースセットには Lombok を入れていない。

理由：テストのクラスは、JUnit でコンストラクターの注入に設定が必要なのでフィールドの注入を使い、定型コードもほとんどないため。

確認方法：自動（コンパイル。テストのソースセットの classpath に Lombok がないので、使うとコンパイルが失敗する）

### entity と集約の同一性

entity と集約の `equals` と `hashCode` は、識別子だけで比べる。手動で書かず、Lombok の `@EqualsAndHashCode(onlyExplicitlyIncluded = true)` と、識別子の項目の `@EqualsAndHashCode.Include` で作る。全ての項目で比べる、引数のない `@EqualsAndHashCode` を付けない。entity と集約は record にせず、class にする。entity と集約には、モジュールのレベルによらず、jMolecules の注釈（`@Entity`・`@AggregateRoot`）と、識別子の項目の `@Identity` を付ける。

理由：entity は、状態が変わっても同じものとして扱うため。全ての項目で比べると、状態が変わったときに、同じ entity が等しくなくなる。record には Lombok の `@EqualsAndHashCode` を付けられず、record の `equals` は全ての項目で比べるため。注釈を付けるのは、自動の検査（`EntityEqualityTest`、`EntityEqualityAssertion`）が、注釈と基底クラスの継承で対象を決めるため。

確認方法：

- record にしない、`equals` と `hashCode` が識別子の項目だけを使う：自動（ArchUnit の `EntityEqualityTest`。注釈の付いたクラスと基底クラスの継承先が対象）
- 注釈を付ける、手動で書かず Lombok で作る：レビュー（注釈のない entity は自動の検査の対象にならない）

### 名前の形

| 対象 | 形 | 例 |
|------|----|----|
| リポジトリの port（domain） | `XxxRepository` | `OrderRepository` |
| 参照用のリポジトリの port（application） | `XxxQueryRepository` | `OrderQueryRepository` |
| jOOQ の実装 | `JooqXxxRepository` | `JooqOrderRepository` |
| service（レベル A） | 参照は `XxxQueryService`、更新は `XxxCommandService` ※4 | `OrderQueryService`、`OrderPlacementCommandService` |
| service（外部の呼び出し） | `XxxGatewayService` | `PaymentGatewayService` |
| イベントのハンドラー | `XxxHandler` | `CartChangedHandler` |
| ジョブ | `XxxJob`（設定の型も `application/job/`） | `CartCleanupJob`、`CartCleanupProperties` |
| Config | `<モジュール>Config`。adapter ごと・条件ごとの Config は技術の名前 | `ShippingConfig`、`StripeConfig` |
| 公開の API | `<機能>Api`（提供する側の機能の名前。呼ぶ側の名前を入れない） | `PaymentApi`、`StockReservationApi` |
| 腐敗防止層の port | `<相手>Directory`（使う層の `port/`） | `OrderDirectory` |
| その実装 | `<相手>ApiDirectory`（`infrastructure/directory/`） | `OrderApiDirectory` |
| イベント | 過去形 | `OrderShipped` |

※4：レベル A の service は、名前を参照・更新・外部の呼び出しのどれかで終える。用途の名前は前に付けてよい（例：`QuoteQueryService`）。外部の呼び出しには、他のモジュールを経て外部のサービスを呼ぶもの（商品画像の変換・保存）も含む。レベル B も、参照だけか更新だけと決まっている service は同じ形にし、読み書きが混ざる service だけを `XxxService` にする。

ハンドラーとジョブは、service を呼ぶだけにし、処理は application の service に置く（置き場所は[バックエンドのアーキテクチャ](../02-設計/backend-architecture.md)の「層とパッケージ」）。port・集約・entity には依存しない（モジュールの外の `config/event` のジョブは除く）。

リスナーのメソッド（`@EventListener`、またはそれをメタアノテーションに持つ注釈）を宣言したクラスは `Handler`、`@Scheduled` のメソッドを宣言したクラスは `Job` で終える。両方を持つクラスは作らない。

別のモジュールに同じ単純名のクラスがあってよい（Spring の Bean の名前は完全修飾名にしている）。

理由：クラスの名前から、役割（port、実装、用途）と置き場所が分かるようにするため。

確認方法：リポジトリ・腐敗防止層・service は自動（ArchUnit）、ハンドラーとジョブの名前と依存は自動（`HandlerAndJobTest`）、Config・公開の API とイベントはレビュー

### 細かいコードの書き方

- 条件が 1 つの検索を、Query の record で包まない。
- 引数をそのまま返すだけのメソッドの戻り値は、`void` にする。
- 代入だけのコンストラクターは、手動で書かず、引数に `lombok.NonNull` を付けて Lombok で作る。Command の項目、`api/` の型の項目、presentation（Controller と Mapper）には付けない（「null の扱い」）。
  - 引数をコピーする・検査するコンストラクターは、手書きでよい。
  - コンストラクターに処理のある enum は、対象でない。
- `catch` の変数の名前は `e` にする。
- lambda の中から別の検索を呼ばない（N+1 に見える）。1 回だけの callback は呼んでよい。
- 添字の `for` を避ける。
- `Optional` は `isEmpty` と `get` に分けず、`map` でつなぐ。
- 項目を 1 つずつ設定・組み立てる処理（`record.setXxx` の連続、多くの引数の `new`）は、まとまり（住所、購入者、日時など）ごとに空行で分ける。
  - 必要なら、まとまりにコメントを付ける。
  - 全体を探して直さず、触ったときに直す。
- 集約は、状態を判定・参照するメソッドを前に集め、状態を変えるメソッドを業務の流れの順に並べる。

理由：同じ処理を同じ形で書き、読むときに書き方の違いで迷わないようにするため。

確認方法：レビュー

### インスタンスを作らないクラス

static のメンバーだけの最上位のクラス（定数や補助の関数をまとめたもの）は `final` にし、コンストラクターを `private` にする（Lombok の `@NoArgsConstructor(access = AccessLevel.PRIVATE)` でも、手動でもよい）。enum・record・interface・注釈は対象でない。検査に Checkstyle の `HideUtilityClassConstructor` は使わない（ソースを読むので、Lombok で作るコンストラクタが見えずに誤検出される）。

理由：インスタンスを作っても使い道がなく、作れると使い方を誤るため。

確認方法：自動（ArchUnit）

### 書式

Java の整形は IntelliJ IDEA の Reformat Code を推奨し、強制しない（CI と commit の前の hook では検査しない）。既存のファイルの書式だけを修正する変更は、他の変更と同じ commit に混ぜない。理由：差分のレビューと `git blame` を読みやすく保つため。

import は次のグループの順に並べ、グループの間は空行 1 行で分け、グループの中は文字コードの順にする。使われていない import と、`*` の import（static を含む。例外は設けない）は書かない。

| 順 | グループ |
|----|----------|
| 1 | `java`・`javax` 以外 |
| 2 | `java`・`javax` |
| 3 | static |

- IntelliJ の Optimize Imports を上の表の並びにする設定と、エージェントが整形するときの注意は、[開発環境の起動](../06-手順書/setup.md)の「IDE の設定」にある。
- import は、全てのソースセットで Checkstyle（`backend/ecsite/config/checkstyle/checkstyle.xml`）が検査し、違反があれば `./gradlew check` と CI が失敗する。Checkstyle は import を修正しないので、使われていない import は削除し、順序の違反は並べ替え、`*` の import は個々の import に書き換える。

理由：今のコードは IntelliJ の書式でほぼそろい、Spotless で強制すると読みやすさが下がる変更が出たため（[issue #19 のコメント](https://github.com/roger88106/ec-site/issues/19)）。

確認方法：

- 整形：なし
- import：自動（Checkstyle）

## 設定の値

### 設定の値の型

- 設定は `@ConfigurationProperties` の record で受け、`@Validated` を付ける。型は使う層に置く（画像の変換の設定は `infrastructure/converter/` など）。
- 設定の型と、その項目からたどれる `com.ecsite` の型は、record か enum にする。理由：record には Lombok の `@ToString`・`@Data`・`@Value` を付けられず、値を出力する `toString` を Lombok が作らないため。
- 接頭辞は `ecsite.<モジュール>`、まとまりを分けるときは `ecsite.<モジュール>.<範囲>`（`ecsite.media.storage` など）、モジュールでない共通の設定は `ecsite.<範囲>`（`ecsite.security` など）。
- 環境で変わる値（接続先・資格情報・ID・バケット名）は既定値を持たず必須にし（BR-31）、環境によらない値（上限、時間など）だけ既定値を持つ ※5。
- 外部のクライアント（`RestClient` など）は、Config の `@Bean` で作り、使うクラスにコンストラクターで注入する。
  - テストは、Config の static メソッドで同じ設定を作る。
  - 外部のクライアントを使う実装のクラスは、public にしない（port を通さず具象に依存させないため）。設定の切り替えのテストが具象を見るなら、public にしてよい。
- 設定の型は、`EcSiteApplication` の `@ConfigurationPropertiesScan` だけで登録し、本番のコードでは `@EnableConfigurationProperties` を使わない。理由：登録だけのクラスを、モジュールごとに置かないため。
- 設定の型は、`com.ecsite.config` と `com.ecsite.module` の下に置く（スキャンの範囲を、この 2 つに限る）。理由：統合テストのクラスパスにある、構成の検査の見本の型を登録しないため。条件で切り替える実装（mock など）の設定の型には、実装と同じ条件の注釈を付ける。
- モジュールの `@Configuration` のクラスは、他の Bean を作るときだけ、`infrastructure/`（またはその下）に置く。
- 時間の値には、`@NotNull` と `@DurationMin` を付ける。下限は、ミリ秒で使う値は 1ms、秒で使う値（署名付き URL の有効期間など）は 1 秒にし、0 に意味がある値（保存期間など）だけ 0 以上にする。
- presentation は設定の値の型を受け取らず、必要な値は application の service が読んで view で返す（`api/` は対象外）。
- 定期の処理の間隔も設定の型の項目で受け、`@Scheduled` は SpEL で設定の型の Bean を参照する（`${...}` の既定値を注釈に書かない）。注釈が定数しか取らず、環境で変えない値（定期の処理のロックの上限など）は、設定にせず定数にし、理由をコメントに書く。
- 秘密の値（鍵、パスワード、署名の鍵、ソルト）を持つ設定の record は、`toString` を上書きして秘密の値を `***` にする（`StripeProperties` の形。項目の決め方は `ConfigurationPropertiesTest`）。理由：record の既定の `toString` は全ての項目を出し、ログから秘密の値が漏れるため。

※5：本番では設定しない接続の値（S3 互換ストレージの接続先と資格情報。本番は AWS の既定と IAM ロール）は任意にし、本番で使う値（path style を使わない）を既定値にする。

理由：設定を忘れたまま、別の環境の値で動き出さないようにするため（足りなければ起動に失敗する）。

確認方法：

- 設定の値の型：自動（起動のテスト）。設定の型と、その項目からたどれる型が record か enum であることは自動（`ConfigurationPropertiesTest`）。`@EnableConfigurationProperties` を使わないこと、設定の型と `@Configuration` の置き場所、presentation の依存は自動（ArchUnit）。時間の値の下限は単体テスト。型の置き場所と接頭辞、`@Scheduled` の間隔の取り方、外部のクライアントの作り方はレビュー
- 秘密の値の `toString`：`toString` の宣言は自動（`ConfigurationPropertiesTest`）。値のマスクは単体テスト（`toString` に秘密の値が含まれないこと）

## jOOQ の書き方

### 検索と更新と値の取り出し

- ループの中で SQL を実行しない。
  - 複数行の挿入・upsert は 1 つの `insert ... values` に、更新は `update ... from (values ...)` にまとめる。
  - 行ごとに実行する必要があるときは、理由をコメントに書く。
- JDBC の batch は使わない。制約違反の変換が `getCause()` だけをたどるため。
- 1 対 1 の 2 回の検索は、JOIN で 1 回にする。`MULTISET` は、複数の親の子の一覧を読むときだけに使う。
- `INSERT ... RETURNING` を CTE で読み直さない（同時の挿入が見えないため）。
- 位置で値を取らない。`r.value1()` ではなく `r.get(FIELD)` を使う。
  - 計算した列は、ローカル変数に置いた `Field` で取る。
  - 1 列だけの選択の `Record1::value1` は、使ってよい。
- 同じ変換は、`row(...).mapping(Xxx::new)` の `SelectField` の定数にする。
  - 列を組み合わせるときは、`Records.mapping` で包む。
  - 列の並びは変換先の項目の順にし、その旨をコメントに書く。
- Repository の実装は、定数を「取得列と変換」、検索のメソッドを「検索処理」の区切りに置く。

```java
// ============================== 取得列と変換 ==============================
private static final SelectField<Prefecture> PREFECTURE_ROW =
        row(PREFECTURE.CODE, PREFECTURE.NAME).mapping(Prefecture::new);

// ============================== 検索処理 ==============================
// 列の並びは PostalAddress の項目の順にする
dsl.select(POSTAL_CODE.POSTAL_CODE_, PREFECTURE_ROW, MUNICIPALITY_ROW, POSTAL_CODE.TOWN_NAME)
        .from(POSTAL_CODE)
        ...
        .fetch(Records.mapping(PostalAddress::new));
```


理由：jOOQ の書き方の違いによる N+1 と、制約違反の見逃しを避けるため。

確認方法：レビュー

### 行をロックする検索

`FOR UPDATE` などで複数の行をロックする検索は、並び順（主キーの `ORDER BY` など）を指定し、ロックを取る順序をそろえる。

理由：同じ行を違う順でロックすると、並行の処理がデッドロックしうるため。

確認方法：レビュー

## 静的解析

### null の扱い

- main の `com.ecsite` の下（生成したコードの `com.ecsite.jooq`、`com.ecsite.api` を除く）では、注釈のない引数・戻り値・フィールドを null でないとみなす（NullAway の設定は `backend/ecsite/build.gradle.kts`）。
- null を取りうる所には JSpecify の `org.jspecify.annotations.Nullable` を付け、他の `Nullable`（`jakarta.annotation`、`javax.annotation`、`org.springframework.lang`）は使わない。配列や修飾した型では型の直前に付け、迷ったら JSpecify の位置にする（`String @Nullable []` など）。
- null を取りうる型引数と配列の要素にも `@Nullable` を付ける（`AtomicReference<@Nullable Entry>`、`@Nullable String[]`）。配列そのものが null を取るときは、上の `String @Nullable []` の形にする。理由：JSpecify mode の NullAway は型引数の null も検査するので、付けないと、null を入れるコードがコンパイルエラーになるため。
- 選び方：
  - null が正しい値（API の応答の省略できる項目、DB の null を取りうる列など）は `@Nullable` にし、それ以外は null を作らない書き方にする。
  - 値がないことを返す参照のメソッド：`findXxx` は `Optional`（一覧なら空の一覧）を返し、`getXxx` は `NOT_FOUND`（404）を投げる。集約の null を取りうるフィールドは `@Nullable` にする。
  - getter は、値の有無が状態に依存しないなら `Optional`（`Cart.memberId()`）、状態で決まるなら `@Nullable`（`Order.cancellation()`）を返す。後者は、呼ぶ側が状態を確認してから `Objects.requireNonNull` で受ける。
- `@Nullable` の値を受ける `Objects.requireNonNull` のメッセージは、null でない根拠の状態を肯定の文で書く（「キャンセルした注文にはキャンセルの記録がある」）。メッセージのない呼び出し（`Operator` の生成など）は対象外。
- jOOQ のレコード、OpenAPI から生成した型、外部のライブラリの getter は、`@Nullable` が付いていなければ NullAway が確認しない。null を取りうる値は、渡す前に null を確認するか、`@Nullable` の引数か `Optional` で受け、確認せずに `@Nullable` のない引数に渡さない。
  - ローカル変数には `@Nullable` を付けない。
  - jOOQ で 1 件を取るときは、`fetchOptional` にする。
- IDE の null の誤検出を消すために `Objects.requireNonNull` で包まない。null の判定は CI の NullAway を正とする。
- メソッドの引数には、入口（service と `api/` の公開メソッド）かどうかによらず、`lombok.NonNull` を付けず、同じ null の検査も書かない。null はコンパイルの時に NullAway で防ぐ。
- `lombok.NonNull` を付けるのは、コンストラクターの引数（Lombok で作るもの、手書きのもの、record の項目）だけにし、実行時にも null を防ぐ。ただし、入口にあたる Command の項目と `api/` の型の項目には付けない。理由：DB から再構築するときの jOOQ の値は、NullAway が確認しないため（上の jOOQ の箇条）。この理由はコンストラクターにだけ当てはまる。メソッドの呼び出し元は、全て NullAway の検査の範囲にある。ただし、NullAway が確認しない getter の値は、呼び出し元が渡す前に確認する。
  - 投げる例外は `NullPointerException` のままにする（`IllegalArgumentException` が `NullPointerException` に変わってよい）。
  - presentation（Controller と Mapper）には付けない。
  - null で業務のエラーを確認するテストは削除しない。null を渡すだけのテストは追加しない。
- 分岐網羅（C1）のカバレッジの基準が変わったら、[テストの実行方法](../06-手順書/running-tests.md)の「カバレッジと mutation score の基準の検査」の決め方で、基準を書き換える。

理由：null の誤りを、Spring の API の注釈（同じ JSpecify）も含めて、実行より前のコンパイルで見つけるため。

確認方法：自動（NullAway、JSpecify 以外の Nullable は Checkstyle）、`@Nullable` と `Optional` の選び方、ローカル変数の `@Nullable`、`lombok.NonNull` を付ける所はレビュー

### 検査を抑えるとき

- Error Prone と NullAway の報告は修正する。次のものだけ、最も狭い範囲（宣言 1 つ）に `@SuppressWarnings("<検査の名前>")` を付ける。
  - 誤った報告（フレームワークが初期化するフィールドなど）
  - 修正すると振る舞いが変わるもの
  - mock（本番で動かないコード）で、修正する手間に見合わないもの
- 抑える理由は `@SuppressWarnings` の直前の行に `//` のコメントで書く。他の注釈が間にあるときは、その注釈の行を飛ばして直前の行に書く。
- 検査を全体で無効にする、重大度を変えるのは `backend/ecsite/build.gradle.kts`（今無効にしている検査と理由もここ）で行い、先に spec で決める。意味のない注釈を追加しないと消えない報告は、注釈でなく設定で扱う。生成したコードは検査しない。

```java
// 本番で動かない mock。body は HTTP の本文として送るだけなので、配列の成分を許す
@SuppressWarnings("ArrayRecordComponent")
public record SignedNotification(byte[] body, String signature) {
}
```

理由：検査を抑える範囲と理由が見えれば、後で外せるかをレビューで判断できるため。

確認方法：`@SuppressWarnings` の理由のコメントは自動（`scripts/ci/java/java-rules.mjs`）

## マイグレーション

### 前のリリースのアプリが動き続けられる変更だけにする

マイグレーションはデプロイごとに 1 回適用し、起動時には適用しない。適用してからアプリを入れ替えるまでは、前のバージョンのアプリが新しいスキーマで動く。そのため、前のリリースのアプリが動き続けられる変更だけにする。次の変更は 1 つのリリースでせず、下の 3 段に分ける。

- 表・列の削除、改名、列の型の変更（型と長さを変えずに、照合順序だけを変えるときを除く ※6）
- 既存の列を NOT NULL にすること、既定値のない NOT NULL の列の追加
- 既存の列の既定値の削除（IDENTITY の解除 `DROP IDENTITY` と生成列の解除 `DROP EXPRESSION` を含む） ※7

| 段 | リリース | すること |
|----|----------|----------|
| 1 | 最初 | 新しい表・列を追加する（前のバージョンのアプリは使わない） |
| 2 | 次 | アプリを新しい表・列に切り替えてリリースする |
| 3 | その次 | 使わなくなった表・列を削除する ※8 |

※6：照合順序だけを変えても、前のリリースのアプリが実行する SQL は、そのまま動くため。

※7：前のリリースのアプリは既定値を前提に列を指定せずに INSERT するので、NOT NULL の列では失敗し、NULL を許す列では値が NULL に変わるため。既定値の削除は段 1 がなく、段 2 でアプリが列に値を必ず書くようにし、段 3 で既定値を削除する。IDENTITY の解除と生成列の解除も、列が自動で値を持たなくなるので、同じ扱いにする。

※8：段 3 の削除（既定値の削除を含む）のマイグレーションには、どのリリースで使わなくなったかをコメントに書く。

理由：前のバージョンのアプリが、新しいスキーマで失敗しないため。

確認方法：レビュー。本番の環境ができて最初のリリースの前に、PostgreSQL のマイグレーションの linter（Squawk など）で自動にするかを決める

### 前方一致で検索する文字列の列は、照合順序を C にする

前方一致（`startsWith`、`LIKE 'x%'`）で検索する文字列の列は、列の定義に `COLLATE "C"` を書く。既存の列を C にするときは、その列で並び替える・大小を比べる結果が変わらないことを、列の値の文字の種類で確認する。

理由：照合順序が C でない列の前方一致は、B-tree の索引を使えず、テーブルを全件走査するため。DB の既定の照合順序は環境ごとに違うため、列ごとに書く。

確認方法：レビュー
