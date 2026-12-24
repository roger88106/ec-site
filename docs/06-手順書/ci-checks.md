# CI の検査の script

CI の検査の script（`scripts/ci/`）の一覧と、検査ごとの注。検査が失敗したときに読む。

## 検査の一覧

`scripts/ci/check-all.sh` は、script のテストと検査のフォルダ（`scripts/ci/` の `docs`・`spec`・`ja`・`java`・`config`・`frontend`）の直下の検査を全て実行する（判定の規則は冒頭のコメント）。`ja-text --changed` は分岐点を求めるので、shallow clone では失敗する。YAML・TOML を読む検査はルートの依存（js-yaml・smol-toml）を読むので、先にリポジトリのルートで `pnpm install` を実行する。各検査の確認すること、失敗したときの修正の手順、除外の書き方は、script の先頭のコメントにある。

| script | 目的 |
|--------|------|
| `ac-check` | 進行中の spec の AC、③ の「今有効な AC」の表、有効・変更の AC のテスト名を、AC 一覧と照合する |
| `action-pins` | workflow と複合の action の `uses` が、ローカルの action か、commit の SHA に固定した形であることを確認する |
| `ci-docs` | この表と検査の 1 対 1 の対応と、検査の先頭のコメントを確認する |
| `compose-ports` | compose の全ての ports が `${LOCAL_BIND_ADDRESS:-127.0.0.1}:` で始まることを確認する |
| `doc-refs` | リンクと見出しの参照の先、リンクテキスト、節の番号の参照、見出しの番号、Markdown に書いたパスを確認する |
| `docs-folders` | docs/ の下の全てのファイルが、constitution.md か許可したフォルダーの下にあることを確認する |
| `frontend-rules` | フロントとテストの書き方の規則のうち、Biome の plugin で書けないものを確認する |
| `glossary-ids` | 用語集の識別子の列の名前が、コードかファイルのパスにあることを確認する |
| `gradle-plugins` | Gradle のプラグインの id が、policy.json の gradlePlugins と過不足なく一致することを確認する |
| `ignored-tracked` | 追跡しているファイルが、リポジトリの `.gitignore` で除外の対象になっていないことを確認する |
| `ja-text` | 使わない語（error）がないことを確認する。文脈で決める語と文体の型は、`--warning` で一覧にする |
| `ja-text`（`--changed`） | `develop` から分けた後に追加した行の長い文、読点の多い文、長い表のセルを、注釈の形で示す（失敗にしない） |
| `java-rules` | 列挙型の変換に name() を渡さないこと、@SuppressWarnings に理由があること、テストのソースの `CPD-OFF`・`CPD-ON` の形と対、注釈で重複の検査を止めていないことを確認する |
| `local-ports` | ローカルのポートの一覧（`ports.json`）と、compose・script・文書・設定のポートが食い違わないことを確認する |
| `message-comments` | 文言をキーで引く呼び出しに、表示する内容のコメントがあることを確認する |
| `migrations` | 適用済みのマイグレーションを、変更・削除・改名していないことを確認する |
| `note-numbers` | 文書の注の番号が、1 つの文書の中で重複せず、出る順に並ぶことを確認する |
| `progress` | 1→10 のアーカイブの spec の tasks が、全て済んでいることを確認する |
| `risk` | 変更の危険度を判定し、pull request の本文の判定と比べる |
| `role-permissions` | ロールと権限の対応表が、API の契約と運営者の realm の設定から再作成した表と一致することを確認する ※1 |
| `rule-sections` | 書き方の規則の文書の各節に、`確認方法：` と `理由：` の行があることを確認する |
| `runtime-versions` | workflow が JDK と Node のバージョンを直接書かず、バージョンのファイルを参照していることを確認する |
| `script-deps` | `scripts/ci/`・`scripts/dev/`・`scripts/shared/`・`e2e/` の間の import の向きが、[scripts の設計](../02-設計/scripts.md)の「設計の判断」の依存の向きに合うことを確認する |
| `spec-numbers` | 本番のコード（コメントの外を含む）と、テスト・Error Prone の検査・開発用ツールの各コード・設定のファイル・script のコメントに、spec・plan・tasks の番号がないことを確認する |
| `spec-structure` | spec・plan・tasks と機能仕様の構造と ID を確認する。失敗したら、雛形（`docs/08-spec/templates/`、`docs/03-機能仕様/template.md`）に合わせる |

※1：表は、エンジニアが読む設計の文書で、契約と realm の変更でしか変わらないので、Git に置く。

`scripts/ci/backend/config-defaults.mjs`（設定の型の既定値を環境変数の文書と照合する）は、表に入れていない。CI のビルドのジョブだけで動き、commit の前の hook では動かない（[CI の検査の追加](ci-adding-checks.md)の「補助の script の置き場所」）。

## commit の前の hook

commit の前の hook（[開発環境の起動](setup.md)の「起動」）は、ステージしたファイルに関係する検査と script のテストだけを `check-all.sh` で実行する。CI は全てを実行するので、選び漏れは CI で見つかる。選び方の処理と表は `scripts/dev/hooks/pre-commit-select.mjs`。

| ステージしたファイル | 実行するもの |
|----------------------|----------|
| `scripts/` の下の全てのファイル、`package.json`、`pnpm-lock.yaml` | 全ての検査とテスト |
| `scripts/` の外の、検査・テストが import・require でたどれるファイル | その検査・テスト |
| 検査・テストのソースに、パスか名前が書いてあるファイル（読む設定、除外の一覧など） | その検査・テスト |
| 検査ごとの、読むファイルのパスの正規表現（`CHECK_INPUTS`。Git のファイルの一覧から読む検査）に当たるファイル | その検査と、同じ名前のテスト |
| どれでもよい | `CHECK_INPUTS` で常に実行するとした検査（`doc-refs`、`ignored-tracked`、`ja-text`、`risk`、`spec-numbers`）と、表にない検査 |

- `scripts/` の下で全てを実行するのは、他の script を走査するテストがあり、どの検査に関わるかを表で保つのが難しいため。
- 検査を加えたら、Git のファイルの一覧から読むファイルのパスの正規表現を `CHECK_INPUTS` に書く。書かなければ常に実行される。
- Biome（plugin の規則を含む）は実行しない。フロントの lint は、CI の lint と `scripts/dev/check-frontend.sh` だけで実行する。
- 差分の追加行の文体の検査（`ja-text --changed`）は実行しない。hook が、ステージした追加行の warning を表示するため。
- 検査は、ステージした内容を取り出した一時ディレクトリで実行する。依存を読めるように、元のリポジトリの `node_modules` へのリンクを置く。

## カバレッジと mutation score の基準の検査

基準の値、手順の位置、失敗したときと基準を変えるときの手順は、[テストの実行方法](running-tests.md)の「カバレッジと mutation score の基準の検査」。

## Mermaid の図の描画の検査

文書の Mermaid の図が描画できることを確認する検査。確認すること、対象、失敗したときの修正、Chrome の場所は、`scripts/ci/mermaid/mermaid-check.mjs` の冒頭のコメントにある。

- CI の `docs.yml` だけで実行し、`check-all.sh` と commit の前の hook では実行しない。理由：Chrome とネットワークが必要で遅いため。
- 手元では、ルートで `node scripts/ci/mermaid/mermaid-check.mjs` を実行する。

