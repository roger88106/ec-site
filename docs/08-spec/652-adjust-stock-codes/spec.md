# Spec 652：在庫調整の API の契約とバックエンドから、API が返さないエラーコードを外す

種類：整理　規模：M　ステータス：草案

危険度：高

## 背景と目的

在庫調整の操作（`adjustStock`）ごとのエラーコードの一覧（`x-error-codes`）に、メモが長すぎることを表す `INVALID_STOCK_MEMO` と、注文に由来する理由は選べないことを表す `ORDER_REASON_NOT_SELECTABLE` がある。どちらも在庫調整のドメインが投げるが、API の入力の検証（契約：メモは 500 文字まで、理由は運営者が選べるものだけ）が先に拒否するので、API からは返らない。契約のテスト（AC-274、AC-275）は、2 つの一致を確認する。契約の全体の列挙は、操作ごとの一覧と共通のエラーを合わせたものに一致する。管理 API と店舗 API の列挙を合わせたものは、バックエンドの全てのエラーコードに一致する。このため、契約から外すならバックエンドからも外す。

この spec は、2 つのコードを契約とバックエンドから外す。消費者・運営者に見える振る舞い（API の応答の状態コードとエラーコード）は変えない。追跡の issue は [#652](https://github.com/roger88106/ec-site/issues/652)（[#523](https://github.com/roger88106/ec-site/issues/523) から分けた）。

## スコープ

| 含める | 含めない |
|--------|----------|
| 在庫調整の操作の契約と、管理 API の全体の列挙から、2 つのコードを外す | 他の操作の `x-error-codes` の再点検 |
| 在庫モジュールのエラーコードとメッセージの定義から、2 つのコードを外す | 在庫調整の API の統合テストの変更 |
| 在庫調整のドメインの 2 つの検査が投げる例外を、エラーコードを持たない例外に替える | AC 一覧の変更 |
| 在庫の機能仕様の表「検証と履歴の並び」の修正 | |

決定：

- 規模は M（特例）にする。判定の表では API の契約を変えるので L になる。しかし、plan に書く設計の決定（モジュールをまたぐ決定、API と AC の対応）がなく、機械的な契約の整理なので、[開発の進め方](../../05-開発規則/workflow.md)の「規模」の特例を使う。理由：plan に書く中身がなく、作成と照合の作業だけが増えるため。利用者が 2026-12-03 に同意した。
- 契約とバックエンドから 2 つのコードを外す。利用者が承認した（契約の記載の修正：2026-11-26、バックエンドからも外す形：2026-11-27）。
- ドメインの 2 つの検査は残し、エラーコードを持たない例外（引数の誤りを表す Java の標準の例外）を投げる。理由：同じ在庫調整の、注文 ID と注文番号の一方だけがあるときの検査が、既にこの例外を使っている。この 2 つの検査は、入力の検証を通った後には起きず、プログラムの誤りとして扱えるため。
- 例外のメッセージに、メモの値を入れない。理由：最大 500 文字を超える運営者の入力を、そのまま例外のメッセージ（ログ）に含めないため。
- 検査の順（増減量の範囲、理由、メモ）を確認する既存のテストは、例外のメッセージで区別する形で残す。

## 目的と完了条件

### DS-652-1 契約とバックエンドのエラーコードが、API が返すものと一致する（D / P1）

- **DC-652-1** 在庫調整の操作の `x-error-codes` と、管理 API の全体の列挙に、2 つのコードがない。
- **DC-652-2** 在庫モジュールのエラーコードの定義から 2 つのコードが消え、そのメッセージの定義も消えている。
- **DC-652-3** ドメインの 2 つの検査は残り、エラーコードを持たない例外を投げる。例外のメッセージにメモの値がない。
- **DC-652-4** 在庫の機能仕様の表「検証と履歴の並び」が、メモの 500 文字超を契約の検証で拒否することを示す。

### DS-652-2 検査が通る（D / P1）

- **DC-652-5** エラーコードの契約のテスト（AC-274、AC-275）と、メッセージの契約のテストが通る。
- **DC-652-6** 管理画面と E2E の型の生成と型の検査が通る。
- **DC-652-7** `./gradlew check` が通る。

## 変える範囲

| まとまり | ファイル |
|----------|----------|
| API の契約 | `api/openapi/admin.yaml` |
| コード | `backend/ecsite/src/main/java/com/ecsite/module/inventory/domain/stock/StockAdjustment.java`、`backend/ecsite/src/main/java/com/ecsite/module/inventory/domain/InventoryErrorCode.java`、`backend/ecsite/src/main/java/com/ecsite/module/inventory/application/StockCommandService.java`（Javadoc だけ）、`backend/ecsite/src/main/resources/messages.properties` |
| テスト | `backend/ecsite/src/test/java/com/ecsite/module/inventory/domain/stock/StockAdjustmentTest.java`、`backend/ecsite/src/test/java/com/ecsite/common/message/MessageInterpolationTest.java` |
| 機能仕様 | `docs/03-機能仕様/inventory.md` |

## 非機能要件

- **DN-652-1** API の応答（状態コード、エラーコード）を変えない。
- **DN-652-2** 契約の変更は 2 つのコードを外すことだけにする。DB と画面は変えない。AC 一覧も変えない。
- **DN-652-3** アーカイブした spec を変えない。

## 依存

| 対象 | 関係 |
|------|------|
| [#544](https://github.com/roger88106/ec-site/issues/544)（全体の issue） | 作業ブランチは全体のブランチ `agent/544-cleanup-before-release` から切り、そこへ pull request で入れる |
| [#649](https://github.com/roger88106/ec-site/issues/649)（並行の作業、認証の token の検証） | 変えるファイルは重ならない（契約のファイルとメッセージの定義を変えていない）。AC 一覧は #649 が変えるが、この spec は変えない |

## Non-goals

| 項目 | 理由 |
|------|------|
| 在庫調整の API の統合テストの変更 | メモの 501 文字の 2 件は既に入力の誤り（`INVALID_REQUEST`）を確認し、注文に由来する理由の件は状態コードだけを確認するので、変える必要がないため |
| 他の操作の `x-error-codes` の再点検 | #523 の範囲のため |
| AC 一覧の変更 | AC の内容は変わらないため |

## Open questions

なし。

## tasks

実装は実装役（汎用）に 1 タスクずつ任せる。

- [x] **T652-01-01** [テスト] 在庫調整の単体テストの 4 件を、エラーコードを持たない例外とそのメッセージを確認する形に替え、レッドを確認する（DC-652-3）。内訳は、メモが 500 文字を超える 2 件（作成とコンストラクター）と、注文に由来する理由の 2 件である。後者は、注文に由来する理由を拒否する 1 件（AC-107）と、作成のときに理由の検査をメモの長さの検査より先に行うことを確認する 1 件。
  - 依存：なし
  - 範囲：`StockAdjustmentTest.java`
  - 確認方法：`./gradlew test --tests '*StockAdjustmentTest'` が失敗する
- [x] **T652-01-02** ドメインの 2 つの検査が投げる例外を、エラーコードを持たない例外に替える。Javadoc の `@throws` も修正する（DC-652-3）。
  - 依存：T652-01-01
  - 範囲：`StockAdjustment.java`
  - 確認方法：同じテストが通る
- [x] **T652-01-03** 次の 5 つのファイルから、2 つのコードを外す。1 つの commit にする（DC-652-1、DC-652-2、DC-652-5、DC-652-6）。
  - 依存：T652-01-02
  - 範囲：`admin.yaml`、`InventoryErrorCode.java`、`messages.properties`、`MessageInterpolationTest.java`、`StockCommandService.java`
  - 確認方法：`./gradlew test --tests '*ErrorCodeContractTest' --tests '*MessageContractTest' --tests '*MessageInterpolationTest'`、`pnpm -C frontend/admin typecheck`、`pnpm -C e2e typecheck`
- [x] **T652-01-04** 在庫の機能仕様の表「検証と履歴の並び」を修正する（DC-652-4）。
  - 依存：T652-01-03
  - 範囲：`docs/03-機能仕様/inventory.md`
  - 確認方法：`node scripts/ci/docs/doc-refs.mjs` と `node scripts/ci/ja/ja-text.mjs --warning`
- [ ] **T652-01-05** 段階の最後のレビュー（重要な観点には高性能のモデルを使う）。指摘を修正し、`./gradlew check` を通す（DC-652-7）。
  - 依存：T652-01-04
- [ ] **T652-01-06** spec の最後のレビュー（高性能、検証役を使う）。指摘を修正し、draft の pull request を作る。
  - 依存：T652-01-05
- [ ] **T652-01-07** pull request の前のレビュー（完了の定義と組み込みのコードレビュー、検証役を使う）。指摘を修正する。
  - 依存：T652-01-06
- [ ] **T652-01-08** spec をアーカイブに移し、draft を外す。
  - 依存：T652-01-07
