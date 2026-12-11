# Spec 571：入口とメソッドの引数から `lombok.NonNull` を外す

種類：整理　規模：M　ステータス：確定

危険度：高

## 背景と目的

#558 で、null の検査はコンパイル時の NullAway に任せると決めた。入口（service の公開メソッドの引数、Command の項目、`api/` の公開メソッドの引数）には `lombok.NonNull` を付けない。規則は[バックエンドの書き方](../../05-開発規則/backend-coding.md)の「null の扱い」にある。#567 で NullAway の JSpecify mode を有効にし、型引数の null も検査できるようになった。ところが今のコードには、入口に `lombok.NonNull` が残っている。

この spec は、入口とメソッドの引数から `lombok.NonNull` を外し、規則とコードを合わせる。消費者・運営者に見える振る舞いは変えない。追跡の issue は #571、全体の issue は #544。

## スコープ

| 含める | 含めない |
|--------|----------|
| 入口とメソッドの引数からの `lombok.NonNull` の削除（main のコード） | コンストラクターの引数と record の項目の `lombok.NonNull` |
| 規則の文書（書き方、テストの書き方、バックエンドのレビューの観点）の更新 | 入口に付けないことの自動の検査 |
| null を渡すだけの入口のテスト 1 件の削除 | 他のテストの変更 |
| カバレッジと mutation score の基準の書き換え | アーカイブした spec の変更 |

決定：

1. メソッドの引数には `lombok.NonNull` を付けない。入口以外のメソッド（domain、common、application の private メソッドなど）も同じにする。理由：実行時の検査を残す理由は、DB から再構築するときの jOOQ の値を NullAway が確認しないことである（[バックエンドの書き方](../../05-開発規則/backend-coding.md)の「null の扱い」）。この理由が当てはまるのはコンストラクターだけで、メソッドの呼び出し元は全て NullAway の検査の範囲にある。利用者が認めた（2026-12-11）。
2. `lombok.NonNull` を付けるのは、コンストラクターの引数（Lombok で作るもの、手書きのもの、record の項目）だけにする。ただし、入口である Command と `api/` の型の項目には付けない。presentation（Controller と Mapper）にも付けない（今の規則のまま）。
3. 規則の文書に決定 1、2 を書く。対象は、バックエンドの書き方の「null の扱い」と「細かいコードの書き方」である。あわせて「null の扱い」に、型引数と配列の要素の `@Nullable` の書き方（例：`AtomicReference<@Nullable Entry>`）を加える。理由：JSpecify mode の NullAway は型引数の null も検査するので、付けないと、null を入れる所がコンパイルで失敗するため。
4. null を渡すだけの入口のテスト（商品カタログの公開 API に null の商品 ID を渡し、`NullPointerException` を確認する統合テスト 1 件）を削除する。入口で null を検査しない規則と合わせるため。他のテストは変えない。
5. 入口に付けないことを、検査の script や ArchUnit では確認しない。規則の確認方法は、今と同じくレビューのままにする。必要になれば、pull request の本文に起票の案として書く。
6. 規模は、[開発の進め方](../../05-開発規則/workflow.md)の判定の表では L（全てのモジュールにまたがる）になる。ただし、外す所は規則で機械的に決まる。API・DB・モジュールをまたぐ設計の決定は新たに生じず、plan に書く内容も残らないので、規模 M の特例にする。利用者が認めた（2026-12-11）。
7. OpenAPI から生成した API の型は、NullAway の検査の範囲の外にある。presentation が生成した型の任意の項目を`@Nullable` の付いていない引数に渡していると、今は入口で `NullPointerException` になる。外した後は、より後の処理で例外になるか、誤った値のまま処理が進む。この点を、段階の最後のレビューと、pull request の前のレビューの観点に入れる。
8. 基準（カバレッジの分岐と行、domain の mutation score）を書き換える。値は変更の後に測り、決め方は[テストの実行方法](../../06-手順書/running-tests.md)の「カバレッジと mutation score の基準の検査」に従う。
   - 理由：JaCoCo は Lombok が入れる null の検査の分岐を数えており、入口の引数 1 つに未網羅の分岐が 1 つある。
   - 直近の CI（pull request #671）の値は分岐 82.13%、行 99.47%。基準は分岐 78%、行 97% である。
   - 入口だけを外すと分岐は約 90% になる見込みで、メソッドも外すとさらに上がる。正しい値は、変更の後の `./gradlew check` で測る。
   - PIT の基準 `mutationThreshold`（今は 93）は、domain のメソッドを変えるので `./gradlew pitest` で測って決める。

## 目的と完了条件

### DS-571-1 入口とメソッドの引数に `lombok.NonNull` がない（D / P1）

- **DC-571-1** service の公開メソッドの引数、Command の項目、`api/` の公開メソッドの引数、`api/` の型の項目に、`lombok.NonNull` がない。
- **DC-571-2** 入口以外のメソッドの引数（domain、common、application）に、`lombok.NonNull` がない。
- **DC-571-3** 残すもの（コンストラクターの引数と record の項目。計 133）が、変更の前と同じ所に残っている。

### DS-571-2 規則の文書が今のコードと合う（D / P1）

- **DC-571-4** バックエンドの書き方の「null の扱い」と「細かいコードの書き方」に、決定 1、2 が書いてある。
- **DC-571-5** 「null の扱い」に、型引数と配列の要素の `@Nullable` の書き方が書いてある。
- **DC-571-6** [テストの書き方](../../05-開発規則/test-writing.md)と、バックエンドのレビューの観点にある `lombok.NonNull` の記述が、決定 1、2 と合っている。

### DS-571-3 テストと検査が通る（D / P1）

- **DC-571-7** テストの変更が、決定 4 の 1 件の削除だけである。
- **DC-571-8** カバレッジの基準（分岐と行）と domain の mutation score の基準を、変更の後の値から、決定 8 の決め方で書き換えた。
- **DC-571-9** `./gradlew check` が通る。
- **DC-571-10** `node scripts/ci/docs/doc-refs.mjs`、`node scripts/ci/docs/note-numbers.mjs`、`node scripts/ci/ja/ja-text.mjs` が通る。

## 変える範囲

| まとまり | ファイル |
|----------|----------|
| 規則 | `docs/05-開発規則/backend-coding.md`、`docs/05-開発規則/test-writing.md`、`.claude/skills/review/perspectives/backend.md` |
| コード | `backend/ecsite/src/main/java/com/ecsite/` の下（module の各モジュールと common） |
| テスト | `backend/ecsite/src/integrationTest/java/com/ecsite/module/catalog/api/CatalogApiProductTest.java` |
| 基準 | `backend/ecsite/build.gradle.kts`（`coverageVerification` と `pitest`） |

### 注釈の数

全体のブランチ（`agent/544-cleanup-before-release` の `f524cd08b`）の main のソースで、注釈の数を数えた。行で数えると 394 行、ファイルで数えると 142 ファイルである。

| 区分 | 数 | 扱い |
|------|----|------|
| service の公開メソッドの引数 | 184 | 外す |
| Command の項目（入れ子の record を含む） | 39 | 外す |
| `api/` の公開メソッドの引数 | 57 | 外す |
| `api/` の型（record）の項目 | 1 | 外す |
| domain のメソッドの引数（インスタンスと static） | 125 | 外す |
| common のメソッドの引数 | 10 | 外す |
| application の他のメソッドの引数 ※1 | 3 | 外す |
| domain のコンストラクター ※2 | 85 | 残す |
| common の record の項目 | 21 | 残す |
| application の Query と、application/model の値の record の項目 | 14 | 残す |
| config と infrastructure の、Lombok で作るコンストラクターの項目 | 13 | 残す |
| 合計 | 552 | 外す 419、残す 133 |

※1：private のメソッドと、application/model の record のメソッド。

※2：Lombok で作るもの、手書きのもの、record の項目。

JSpecify の `NonNull`（例外のハンドラーと Web の設定の 2 ファイル）は別の注釈なので、対象外である。

## 非機能要件

- **DN-571-1** 消費者・運営者に見える振る舞いを変えない。null を受けたときに例外になる場所は変わりうる。null は NullAway が防ぐため、正しい呼び出しでは起きない。
- **DN-571-2** アーカイブした spec を変えない。
- **DN-571-3** 残すもの（コンストラクターの引数）を変えない。
- **DN-571-4** 外すのは注釈と、使わなくなった import だけにする。他のコードを変えない。

## 依存

| 対象 | 関係 |
|------|------|
| #567 | 全体のブランチに入っている（前提を満たす） |
| #558 | 方針と規則の元 |
| 並行する spec | 2026-12-11 の時点でない |

## Non-goals

| 項目 | 理由 |
|------|------|
| 入口に付けないことの自動の検査 | 決定 5 |
| config と infrastructure の Lombok で作るコンストラクターの項目 | 規則でコンストラクターには付けるため、残す |
| 生成したコード | NullAway の検査の範囲の外で、`lombok.NonNull` もない |

## Open questions

なし。

## tasks

実装は実装役（汎用）に 1 タスクずつ任せる。[リスク] を付けたタスクは高性能のモデルに任せる。タスク 3〜8 は互いに独立だが、同じ作業ツリーで書くので順に行い、[P] は付けない。

- [x] **T571-01-01** 規則の文書を書き換える（DC-571-4〜6）。
  - 依存：なし
  - 範囲：`docs/05-開発規則/backend-coding.md`、`docs/05-開発規則/test-writing.md`、`.claude/skills/review/perspectives/backend.md`
  - 確認方法：決定 1〜3 と照合して読む。文書の検査（`doc-refs.mjs`、`note-numbers.mjs`、`ja-text.mjs`）が通る
- [x] **T571-01-02** null を渡すだけの入口のテストを削除する（DC-571-7）。
  - 依存：なし
  - 範囲：`backend/ecsite/src/integrationTest/java/com/ecsite/module/catalog/api/CatalogApiProductTest.java`
  - 確認方法：`compileIntegrationTestJava` が通る
- [x] **T571-01-03** catalog から外す（DC-571-1、2）。
  - 依存：なし
  - 範囲：catalog モジュール
  - 確認方法：`compileJava`、`checkstyleMain`、`./gradlew test` が通る（単体テストが落ちたら、テストを変えずに報告する）。残った注釈が、残すものの一覧と合う
- [x] **T571-01-04** [リスク] order・cart・storefront・member から外す（DC-571-1、2）。支払の経路と注文手続きを含む order は金額を扱うため、高性能のモデルに任せる。
  - 依存：なし
  - 範囲：order、cart、storefront、member の各モジュール。order は `order/application/payment/` と `order/application/checkout/` を含む
  - 確認方法：`compileJava`、`checkstyleMain`、`./gradlew test` が通る（単体テストが落ちたら、テストを変えずに報告する）。残った注釈が、残すものの一覧と合う
- [x] **T571-01-05** [リスク] payment から外す（DC-571-1、2）。
  - 依存：なし
  - 範囲：payment モジュール
  - 確認方法：`compileJava`、`checkstyleMain`、`./gradlew test` が通る（単体テストが落ちたら、テストを変えずに報告する）。残った注釈が、残すものの一覧と合う
- [x] **T571-01-06** [リスク] tax・region・reporting から外す（DC-571-1、2）。tax は金額を扱う。
  - 依存：なし
  - 範囲：tax、region、reporting の各モジュール
  - 確認方法：`compileJava`、`checkstyleMain`、`./gradlew test` が通る（単体テストが落ちたら、テストを変えずに報告する）。残った注釈が、残すものの一覧と合う
- [x] **T571-01-07** inventory・media・shipping から外す（DC-571-1、2）。
  - 依存：なし
  - 範囲：inventory、media、shipping の各モジュール
  - 確認方法：`compileJava`、`checkstyleMain`、`./gradlew test` が通る（単体テストが落ちたら、テストを変えずに報告する）。残った注釈が、残すものの一覧と合う
- [x] **T571-01-08** common から外す（DC-571-2）。
  - 依存：なし
  - 範囲：common
  - 確認方法：`compileJava`、`checkstyleMain`、`./gradlew test` が通る（単体テストが落ちたら、テストを変えずに報告する）。残った注釈が、残すものの一覧と合う
- [x] **T571-01-09** 外す所が 0、残す所が 133 であることと、テストの変更が T571-01-02 の 1 件だけであることを確認する（DC-571-1〜3、7）。
  - 依存：T571-01-02〜08
  - 範囲：`backend/ecsite/src/main/java/com/ecsite/` の下
  - 確認方法：`lombok.NonNull` を全文検索して区分ごとに数える。`node scripts/ci/review/test-diff.mjs` でテストの差分を確認する
- [x] **T571-01-10** 重い検査を手元で実行し、結果を確認する（DC-571-9）。
  - 依存：T571-01-09
  - 範囲：なし（確認だけ）
  - 確認方法：`./gradlew check`（重い検査なので、issue 担当の合図を待つ）と `./gradlew pitest` を実行する
  - 注記：基準は CI で測った値から決めるので（テストの実行方法の「カバレッジと mutation score の基準の検査」）、手元の値では書き換えない。基準の書き換え（DC-571-8）は T571-01-12 に移した（issue 担当が決めた）。
  - 結果：`./gradlew check` は 2164 件中 23 件が失敗し、全て、Docker のネットワークの割り当てに失敗して落ちることがある 2 クラス（14 件と 9 件）の失敗だった。2 クラスだけを再実行して通ったので、環境の失敗とした。`./gradlew pitest` は 97.16%（810 件中 787 件を検出）。
- [x] **T571-01-11** 段階の最後のレビュー。観点は 2 つ。外す所と残す所の区分、決定 7 の生成した API の型の任意の項目。重要な観点は高性能のモデルに任せる。指摘を修正する。
  - 依存：T571-01-10
  - 確認する項目：変えたコードを、書き方の規則とレビュー（review.md）と照合する
  - 結果：

    | 時点 | 観点 | モデル | 回数 | token | 時間 | 高 | 必須 | 推奨 | 採用 |
    |------|------|--------|------|-------|------|----|------|------|------|
    | 段階 1 | 外す所と残す所の区分、整理で振る舞いを変えない | 高性能 | 1 | 167273 | 2m21s | 0 | 0 | 0 | 0 |
    | 段階 1 | 決定 7（生成した API の型の任意の項目） | 高性能 | 1 | 194572 | 3m33s | 0 | 0 | 0 | 0 |
    | 段階 1 | 文書と振る舞いの照合、規則と一貫性 | 汎用 | 1 | 87272 | 1m12s | 0 | 1 | 0 | 1 |
    | 段階 1 | 重複を除く | — | 1 | — | — | 0 | 1 | 0 | 1 |

    級が重要の指摘があったので、検証役（高性能、24743 token、26s）に判定させた。偽と判定したものはない。

    - 修正したもの：バックエンドの書き方の「null の扱い」に、配列の要素の `@Nullable` の書き方の例がなかった（DC-571-5）。配列の要素の例を加え、配列そのものが null を取る形と区別した。検証役は、級を重要から軽微に付け直した。
    - 残したもの：なし。
    - 区分の観点：残っている `lombok.NonNull` を区分ごとに数え直した。計 133（85・21・14・13）で、注釈の数の表と合った。
    - 決定 7 の観点：生成した型を受ける全ての presentation のクラスを確認した。任意の項目は、渡す前に null を確認するか、Bean Validation が presentation に届く前に拒否していた。
    - 機械の検査に移したもの：なし（規則の文書の例が 2 つの形（`@Nullable String[]` と `String @Nullable []`）を書き分けているかは、文の意味の確認で、検査の script では判定できないため）。
    - 本文の書き手：修正は 1 行の書き換えで、書き手を使う条件に当てはまらないので、セッションが自分で書いた。
- [ ] **T571-01-12** spec の最後のレビュー。指摘を修正し、draft の pull request を作る。その CI の値から、カバレッジ（分岐と行）と mutation score の基準の値と、理由を書いたコメントの値を、決定 8 の決め方で書き換える（DC-571-8）。
  - 依存：T571-01-11
  - 範囲：`backend/ecsite/build.gradle.kts`（`coverageVerification` と `pitest`）
- [ ] **T571-01-13** pull request の前のレビュー。決定 7 の観点で読む。支払の経路を含むので、文脈を持たない高性能のレビュー役とセキュリティのレビューを加える。指摘を修正し、draft を外す。
  - 依存：T571-01-12
- [ ] **T571-01-14** spec をアーカイブに移す。
  - 依存：T571-01-13
