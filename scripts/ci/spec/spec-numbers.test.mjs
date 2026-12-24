import assert from 'node:assert/strict'
import { spawnSync } from 'node:child_process'
import { mkdirSync, mkdtempSync, rmSync, writeFileSync } from 'node:fs'
import { tmpdir } from 'node:os'
import path from 'node:path'
import { describe, test } from 'node:test'
import { fileURLToPath } from 'node:url'
import { withoutGitEnv } from '../../shared/git/git-env.mjs'
import { keepJavaComments, keepTsComments } from '../../shared/source/strip-comments.mjs'
import { commentsOf, findSpecNumbers, isCommentOnlyJavaFile, isCommentOnlyTsFile, isConfigFile, isProductionFile, isScriptFile } from './spec-numbers.mjs'

describe('本番のコードの spec の番号の検査', () => {
  test('AC・DC などの番号、タスクの番号、spec・plan の番号を見つける', () => {
    const text = [
      '// 配信する画像は WebP にする（AC-68）',
      '/** 共有の基準（DC-49、T6305） */',
      '// plan 001 第 7 節、spec 003',
      '// 配信する画像は、すべて WebP にする',
    ].join('\n')
    assert.deepEqual(
      findSpecNumbers(text).map((hit) => `${hit.line} ${hit.number}`),
      ['1 AC-68', '2 DC-49', '2 T6305', '3 plan 001', '3 spec 003'],
    )
  })

  test('新しい形式と古い形式のタスクの番号を見つける', () => {
    const text = ['// 割引の上限（T011-01-01）', '// 例（T1000-01-01、T11-02-03）', '// 古い形式（T3101）', '// 古い形式の 3 桁（T301）'].join('\n')
    assert.deepEqual(
      findSpecNumbers(text).map((hit) => `${hit.line} ${hit.number}`),
      ['1 T011-01-01', '2 T1000-01-01', '2 T11-02-03', '3 T3101', '4 T301'],
    )
  })

  test('古い形式のタスクの番号は 3〜4 桁だけで、2 桁と 5 桁は見つけない', () => {
    assert.deepEqual(findSpecNumbers('// T10、T30101'), [])
  })

  test('MVP の spec の番号（MVP-001、区切りのない MVP001、空白で区切った MVP 019、全角、# の直後）を見つける', () => {
    const text = ['// MVP-001 の plan の「商品画像」', '// 元の番号（MVP019）', '// 全角（ＭＶＰ－００３）', '// MVP 019 の規則', '// #MVP-001'].join('\n')
    assert.deepEqual(
      findSpecNumbers(text).map((hit) => `${hit.line} ${hit.number}`),
      ['1 MVP-001', '2 MVP019', '3 MVP-003', '4 MVP 019', '5 MVP-001'],
    )
  })

  test('数字の続かない MVP と、MVP で始まる別の語は、番号として見つけない', () => {
    assert.deepEqual(findSpecNumbers('// MVP の spec、MVP-<3 桁の番号>、MVP-、MVPS3'), [])
  })

  test('1→10 の spec の番号（AC-7-1 など）、タスクの番号（T7-01-01）、spec 7・plan 7 を見つける', () => {
    const text = [
      '// 共有の基準（AC-7-1、DC-7-14、US-12-3）',
      '// 規則（BR-7-2、NFR-7-1、DS-7-1、DN-7-4）',
      '// 段階（T7-01-01、T12-02-03）',
      '// spec 7 と plan 12 第 2 節',
    ].join('\n')
    assert.deepEqual(
      findSpecNumbers(text).map((hit) => `${hit.line} ${hit.number}`),
      ['1 AC-7-1', '1 DC-7-14', '1 US-12-3', '2 BR-7-2', '2 NFR-7-1', '2 DS-7-1', '2 DN-7-4', '3 T7-01-01', '3 T12-02-03', '4 spec 7', '4 plan 12'],
    )
  })

  test('バージョンの番号（数字の後に . が続くもの）は spec の番号として見つけない', () => {
    assert.deepEqual(findSpecNumbers('OpenAPI spec 3.1 と spec 3.x に従う'), [])
    assert.deepEqual(
      findSpecNumbers('spec 12 の話。plan 001 と spec 7').map((hit) => hit.number),
      ['spec 12', 'plan 001', 'spec 7'],
    )
  })

  test('番号に似た識別子は見つけない', () => {
    assert.deepEqual(findSpecNumbers('const ACTION = "X-12"; const T10 = 1; const UTF8 = true'), [])
  })

  test('記号と数字の間に区切りのない番号（AC10、DC7-2 など）を見つける', () => {
    const text = ['// 割引の上限（AC10）', '// 共有の基準（DC7-2、US12）', '// 規則（BR3、NFR1、DS4、DN5）'].join('\n')
    assert.deepEqual(
      findSpecNumbers(text).map((hit) => `${hit.line} ${hit.number}`),
      ['1 AC10', '2 DC7-2', '2 US12', '3 BR3', '3 NFR1', '3 DS4', '3 DN5'],
    )
  })

  test('記号で始まる別の語や、記号の後に英字が続く語は、区切りのない番号として見つけない', () => {
    const text = [
      '// ACME10 社、US1A 規格、DNS4 の設定、ADS5、ACTION10、DCI3',
      'const AC = 1; const UTF8 = true; const DC = 2',
    ].join('\n')
    assert.deepEqual(findSpecNumbers(text), [])
  })

  test('16 進の色（# の直後の、全体が 16 進の字で 3・4・6・8 字の語）は、番号として見つけない', () => {
    const text = ["const red = '#DC2626'", 'color: #AC1234;', 'a: #ACE;', 'b: #DC26;', 'c: #DC262680;', 'd: #ac1234'].join('\n')
    assert.deepEqual(findSpecNumbers(text), [])
  })

  test('16 進の色の境界の外（5・7・9 字）の # の直後の語は、番号として見つける', () => {
    const text = ['// #DC123', '// #DC12345', '// #DC1234567'].join('\n')
    assert.deepEqual(
      findSpecNumbers(text).map((hit) => `${hit.line} ${hit.number}`),
      ['1 DC123', '2 DC12345', '3 DC1234567'],
    )
  })

  test('# の直後の語の後に -数字 が続く形（#DC7-2、#AC1-2、#DC12-3）は、色にせず番号として見つける', () => {
    const text = ['// #DC7-2', '// #AC1-2', '// #DC12-3'].join('\n')
    assert.deepEqual(
      findSpecNumbers(text).map((hit) => `${hit.line} ${hit.number}`),
      ['1 DC7-2', '2 AC1-2', '3 DC12-3'],
    )
  })

  test('数字のない 2 字の #DC は、色の規則に関わらず番号の形ではないので見つけない', () => {
    assert.deepEqual(findSpecNumbers('// #DC'), [])
  })

  test('# の直後の番号（#AC-12、# 理由 #BR-3、#T7-01-01、#spec 7、全角の ＃ＡＣ－１０）を見つける', () => {
    const text = ['// #AC-12', '// # 理由 #BR-3', '// #T7-01-01', '// #spec 7', '// ＃ＡＣ－１０'].join('\n')
    assert.deepEqual(
      findSpecNumbers(text).map((hit) => `${hit.line} ${hit.number}`),
      ['1 AC-12', '2 BR-3', '3 T7-01-01', '4 spec 7', '5 AC-10'],
    )
  })

  test('# の直後の、16 進の字でない文字を含む番号（#BR12、#DS1234、#DN3、#T123）を見つける', () => {
    const text = ['// #BR12', '// #DS1234', '// #DN3', '// #T123'].join('\n')
    assert.deepEqual(
      findSpecNumbers(text).map((hit) => `${hit.number}`),
      ['BR12', 'DS1234', 'DN3', 'T123'],
    )
  })

  test('数字の間の区切りに、U+2212、U+2010、U+2011、U+2013 を - と同じに読む', () => {
    const text = ['// AC−12', '// AC‐12', '// AC‑12', '// AC–12', '// T7‐01‐01、DC−7−14、MVP–001'].join('\n')
    assert.deepEqual(
      findSpecNumbers(text).map((hit) => `${hit.line} ${hit.number}`),
      ['1 AC-12', '2 AC-12', '3 AC-12', '4 AC-12', '5 T7-01-01', '5 DC-7-14', '5 MVP-001'],
    )
  })

  test('数字の間の区切りに、長音記号（U+30FC）と横線（U+2012、U+2014、U+2015）も - と同じに読む', () => {
    const text = ['// ＡＣー１２', '// AC―12', '// AC—12', '// AC‒12'].join('\n')
    assert.deepEqual(
      findSpecNumbers(text).map((hit) => `${hit.line} ${hit.number}`),
      ['1 AC-12', '2 AC-12', '3 AC-12', '4 AC-12'],
    )
  })

  test('全角の英字・数字・ハイフンで書いた番号を見つけ、報告する行の文字は正規化の前のものにする', () => {
    const text = ['// 割引の上限（ＡＣ－１０）', '// 共有の基準（ＤＣ-７）', '// タスク（Ｔ０１１－０１－０１）、ｐｌａｎ　００１'].join('\n')
    const hits = findSpecNumbers(text)
    assert.deepEqual(
      hits.map((hit) => `${hit.line} ${hit.number}`),
      ['1 AC-10', '2 DC-7', '3 T011-01-01', '3 plan 001'],
    )
    assert.equal(hits[0].text, '// 割引の上限（ＡＣ－１０）')
  })

  test('全角の文字でも、番号に似た語は見つけない', () => {
    assert.deepEqual(findSpecNumbers('// ＡＣＭＥ１０、ＵＳ１Ａ、ＵＴＦ８'), [])
  })

  test('画面のテスト、生成物、マイグレーションは見ない', () => {
    assert.equal(isProductionFile('backend/ecsite/src/main/java/com/ecsite/Foo.java'), true)
    assert.equal(isProductionFile('frontend/store/src/lib/price.ts'), true)
    assert.equal(isProductionFile('frontend/admin/src/lib/price.ts'), true)
    assert.equal(isProductionFile('frontend/shared/src/lib/format.ts'), true)
    assert.equal(isProductionFile('frontend/store/src/lib/price.test.ts'), false)
    assert.equal(isProductionFile('frontend/store/src/app/Page.test.tsx'), false)
    assert.equal(isProductionFile('frontend/admin/src/test/server.ts'), false)
    assert.equal(isProductionFile('frontend/admin/src/api/generated/schema.ts'), false)
    assert.equal(isProductionFile('backend/ecsite/src/main/resources/db/migration/V1__init.sql'), false)
  })

  test('バックエンドのテスト、テストの補助、Error Prone の検査、開発用のツールの .java は、コメントだけを見る対象にする', () => {
    assert.equal(isCommentOnlyJavaFile('backend/ecsite/src/test/java/com/ecsite/FooTest.java'), true)
    assert.equal(isCommentOnlyJavaFile('backend/ecsite/src/integrationTest/java/com/ecsite/FooIT.java'), true)
    assert.equal(isCommentOnlyJavaFile('backend/ecsite/src/testFixtures/java/com/ecsite/FooFixture.java'), true)
    assert.equal(isCommentOnlyJavaFile('backend/ecsite/src/errorprone/java/com/ecsite/FooCheck.java'), true)
    assert.equal(isProductionFile('backend/ecsite/src/errorprone/java/com/ecsite/FooCheck.java'), false)
    assert.equal(isCommentOnlyJavaFile('backend/ecsite/src/tools/java/com/ecsite/FooTool.java'), true)
    assert.equal(isProductionFile('backend/ecsite/src/tools/java/com/ecsite/FooTool.java'), false)
    assert.equal(isCommentOnlyJavaFile('backend/ecsite/src/main/java/com/ecsite/Foo.java'), false)
    assert.equal(isCommentOnlyJavaFile('backend/ecsite/src/test/resources/application.yml'), false)
    assert.equal(isProductionFile('backend/ecsite/src/test/java/com/ecsite/FooTest.java'), false)
    assert.equal(isProductionFile('frontend/store/src/lib/price.test.ts'), false)
    assert.equal(isCommentOnlyJavaFile('frontend/store/src/lib/price.test.ts'), false)
  })

  test('設定のファイル（ルートの .ts・.mjs・.cjs、各パッケージ直下の *.config.ts・*.config.mjs、Gradle の *.gradle.kts）を対象にする', () => {
    for (const file of [
      'knip.ts',
      'eslint.mjs',
      '.pnpmfile.cjs',
      'e2e/playwright.config.ts',
      'e2e/playwright.showcase.config.ts',
      'frontend/admin/vite.config.ts',
      'frontend/store/next.config.ts',
      'frontend/shared/vitest.config.mjs',
      'backend/ecsite/build.gradle.kts',
      'backend/ecsite/settings.gradle.kts',
    ]) {
      assert.equal(isConfigFile(file), true, file)
    }
  })

  test('設定のファイルでないものは、対象にしない（入れ子のディレクトリ、*.config でない .ts、他の拡張子）', () => {
    for (const file of [
      'scripts/ci/foo.mjs',
      'e2e/src/data.ts',
      'e2e/playwright.ts',
      'frontend/admin/src/foo.config.ts',
      'frontend/admin/package.json',
      'frontend/other/vite.config.ts',
      'package.json',
      'backend/ecsite/gradle/wrapper/gradle-wrapper.properties',
      'backend/ecsite/src/main/resources/messages.properties',
      'backend/ecsite/gradle/libs.versions.json',
      'frontend/admin/gradle.properties',
      'backend/ecsite/src/main/java/com/ecsite/Foo.java',
    ]) {
      assert.equal(isConfigFile(file), false, file)
    }
    assert.equal(isProductionFile('knip.ts'), false)
  })

  test('バージョンカタログ（*.versions.toml）と gradle.properties を、コメントだけを見る設定のファイルにする', () => {
    for (const file of ['backend/ecsite/gradle/libs.versions.toml', 'backend/ecsite/gradle/test.versions.toml', 'backend/ecsite/gradle.properties']) {
      assert.equal(isConfigFile(file), true, file)
      assert.equal(isProductionFile(file), false, file)
    }
  })

  test('libs.versions.toml は、行頭と行末の # のコメントの番号を見つけ、文字列の値の中の # は見ない', () => {
    const text = [
      '# AC-12 のため',
      '[versions]',
      'spring-boot = "4.1.2" # AC-12',
      'a = "a#AC-1"',
      "name = 'a#AC-1'",
      'esc = "x\\"#AC-2"',
      'multi = """',
      '#AC-3',
      '"""',
      'lit = \'\'\'',
      '#AC-4',
      "'''",
      'after = 1 # DC-9',
    ].join('\n')
    assert.deepEqual(
      findSpecNumbers(commentsOf('backend/ecsite/gradle/libs.versions.toml', text)).map((hit) => `${hit.line} ${hit.number}`),
      ['1 AC-12', '3 AC-12', '13 DC-9'],
    )
  })

  test('gradle.properties は、行頭の # と ! のコメントだけを読み、値の途中の # は見ない', () => {
    const text = [
      '# AC-12',
      '! AC-13',
      '  # AC-14（先頭に空白）',
      'org.gradle.jvmargs=-Xmx2g #AC-12',
      'a=b \\',
      '# AC-15（行の継続で、値の一部）',
      'c=d',
      '#T123',
    ].join('\n')
    assert.deepEqual(
      findSpecNumbers(commentsOf('backend/ecsite/gradle.properties', text)).map((hit) => `${hit.line} ${hit.number}`),
      ['1 AC-12', '2 AC-13', '3 AC-14', '8 T123'],
    )
  })

  test('Gradle の Kotlin の設定は、入れ子のコメントの後半の番号を見つける', () => {
    const text = '/* 外 /* 内 */ AC-12 */\nval a = 1 /* x /* y */ z */ // T123'
    assert.deepEqual(
      findSpecNumbers(commentsOf('backend/ecsite/build.gradle.kts', text)).map((hit) => `${hit.line} ${hit.number}`),
      ['1 AC-12', '2 T123'],
    )
  })

  test('Gradle の Kotlin の設定は、raw 文字列の中の番号と、引用符を含む raw 文字列の中の番号を見ない', () => {
    const text = ['val a = """AC-12"""', 'val b = """a "b" AC-12"""', 'val c = """', '// AC-13', '/* DC-1 */', '"""', '// 本物 US-5'].join('\n')
    assert.deepEqual(
      findSpecNumbers(commentsOf('backend/ecsite/build.gradle.kts', text)).map((hit) => `${hit.line} ${hit.number}`),
      ['7 US-5'],
    )
  })

  test('Gradle の Kotlin の設定は、文字列の埋め込みの中の引用符を文字列の始まりと読み違えない', () => {
    const text = [
      'val d = "${dir.replace("/", "//")}/T123"',
      'val e = "${a /* AC-7 */}"',
      'val f = """${x.replace("a", "//")} T123"""',
      "val g = '\"' // US-2",
      'val h = "\\"//T123"',
    ].join('\n')
    assert.deepEqual(
      findSpecNumbers(commentsOf('backend/ecsite/build.gradle.kts', text)).map((hit) => `${hit.line} ${hit.number}`),
      ['2 AC-7', '4 US-2'],
    )
  })

  test('Gradle の設定のファイルは、コメントの番号だけを見つける（文字列は見ない）', () => {
    const text = [
      'tasks.withType<JavaCompile> {',
      '    // 誤った報告を消すため（spec 18 第 6 節）',
      '    /* ブロック DC-5 */',
      '    println("AC-12")',
      '}',
    ].join('\n')
    assert.deepEqual(
      findSpecNumbers(commentsOf('backend/ecsite/build.gradle.kts', text)).map((hit) => `${hit.line} ${hit.number}`),
      ['2 spec 18', '3 DC-5'],
    )
  })

  test('TypeScript・mjs・cjs の設定のファイルは、コメントの番号だけを見つける（文字列とテンプレートは見ない）', () => {
    const text = [
      '/**',
      ' * E2E の設定（plan 004 第 6.1 節）',
      ' */',
      "const a = 'AC-1'",
      'const b = `T011-01-01 ${a}`',
      'export default {} // US-3',
    ].join('\n')
    for (const file of ['e2e/playwright.config.ts', 'frontend/admin/vite.config.mjs', 'knip.ts', '.pnpmfile.cjs']) {
      assert.deepEqual(
        findSpecNumbers(commentsOf(file, text)).map((hit) => `${hit.line} ${hit.number}`),
        ['2 plan 004', '6 US-3'],
        file,
      )
    }
  })

  test('テストの Javadoc と行のコメントの番号を見つける', () => {
    const text = [
      '/** 注文の合計を確かめる（AC-12） */',
      'class OrderTest {',
      '  // 在庫が足りない場合（T186-04-05）',
      '  void test() {}',
      '}',
    ].join('\n')
    assert.deepEqual(
      findSpecNumbers(keepJavaComments(text)).map((hit) => `${hit.line} ${hit.number}`),
      ['1 AC-12', '3 T186-04-05'],
    )
  })

  test('@DisplayName の文字列の番号は見つけない', () => {
    const text = ['class OrderTest {', '  @DisplayName("AC-12 注文の合計を返す")', '  void test() {}', '}'].join('\n')
    assert.deepEqual(findSpecNumbers(keepJavaComments(text)), [])
  })

  test('テストの補助（testFixtures）のコメントの番号を見つける', () => {
    const text = ['public final class OrderFixture {', '  // spec 12 のデータ', '  static int id = 1;', '}'].join('\n')
    assert.deepEqual(
      findSpecNumbers(keepJavaComments(text)).map((hit) => `${hit.line} ${hit.number}`),
      ['2 spec 12'],
    )
  })
})

describe('scripts/ の下の script のコメントの spec の番号の検査', () => {
  test('scripts/ の下の .mjs・.cjs・.sh と、拡張子のない hook の script を、コメントだけを見る対象にする', () => {
    for (const file of [
      'scripts/ci/spec/spec-numbers.mjs',
      'scripts/ci/spec/spec-numbers.test.mjs',
      'scripts/shared/git/git-files.mjs',
      'scripts/dev/foo.cjs',
      'scripts/ci/check-all.sh',
      'scripts/dev/hooks/pre-commit',
    ]) {
      assert.equal(isScriptFile(file), true, file)
    }
  })

  test('scripts/ の下でも script でないファイルと、scripts/ の外のファイルは対象にしない', () => {
    for (const file of [
      'scripts/ci/ja/ja-text.json',
      'scripts/shared/lock.d.mts',
      'scripts/dev/windows/exclude-ports.ps1',
      'scripts/ci/report/testdata/pit-mutations.xml',
      'e2e/scripts/seed.ts',
      'docker/seaweedfs/init.sh',
      'knip.ts',
    ]) {
      assert.equal(isScriptFile(file), false, file)
    }
  })

  test('.mjs・.cjs の script は、コメントの番号だけを見つける（文字列、テンプレート、正規表現のリテラルは見ない）', () => {
    const text = [
      '// 検査の対象（T284-01-02）',
      "const input = 'AC-1'",
      'const name = `spec 7 ${input}`',
      'const pattern = /DC-3/',
      '/** 判定（plan 12） */',
    ].join('\n')
    for (const file of ['scripts/ci/foo.mjs', 'scripts/ci/foo.test.mjs', 'scripts/dev/foo.cjs']) {
      assert.deepEqual(
        findSpecNumbers(commentsOf(file, text)).map((hit) => `${hit.line} ${hit.number}`),
        ['1 T284-01-02', '5 plan 12'],
        file,
      )
    }
  })

  test('.sh と hook の script は、# のコメントの番号だけを見つける（引用符の中は見ない）', () => {
    const text = ['#!/usr/bin/env bash', '# 全ての検査を実行する（AC-7-1）', 'echo "T7-01-01"', "echo 'spec 3' # US-2"].join('\n')
    for (const file of ['scripts/ci/check-all.sh', 'scripts/dev/hooks/pre-commit']) {
      assert.deepEqual(
        findSpecNumbers(commentsOf(file, text)).map((hit) => `${hit.line} ${hit.number}`),
        ['2 AC-7-1', '4 US-2'],
        file,
      )
    }
  })
})

describe('フロントのテストと E2E のコメントの spec の番号の検査', () => {
  const numbers = (text) => findSpecNumbers(keepTsComments(text)).map((hit) => `${hit.line} ${hit.number}`)

  test('フロントのテスト、テストの補助、E2E の全ての TypeScript を、コメントだけを見る対象にする', () => {
    for (const file of [
      'frontend/store/src/lib/price.test.ts',
      'frontend/admin/src/features/order/pages/OrderListPage.test.tsx',
      'frontend/shared/src/lib/format.test.ts',
      'frontend/store/src/test/render.tsx',
      'frontend/admin/src/features/order/test/factory.ts',
      'e2e/tests/cart.spec.ts',
      'e2e/src/waits.ts',
      'e2e/showcase/capture.spec.ts',
      'e2e/playwright.config.ts',
      'e2e/playwright.showcase.config.ts',
      'e2e/scripts/seed.ts',
    ]) {
      assert.equal(isCommentOnlyTsFile(file), true, file)
    }
  })

  test('本番のコード、バックエンドのテスト、TypeScript でない E2E のファイルは対象にしない', () => {
    for (const file of [
      'frontend/store/src/lib/price.ts',
      'frontend/store/src/api/generated/schema.ts',
      'backend/ecsite/src/test/java/com/ecsite/FooTest.java',
      'e2e/package.json',
      'e2e/biome.jsonc',
      'e2e/fixtures/photo.avif',
    ]) {
      assert.equal(isCommentOnlyTsFile(file), false, file)
    }
  })

  test('E2E とフロントのテストのコメントの番号を見つける', () => {
    const text = [
      '// 完了の表示（AC-12）',
      "test('注文できる', async () => {",
      '  /* spec 226 の規則 */',
      '  await page.goto(url) // T186-04-05',
      '})',
    ].join('\n')
    assert.deepEqual(numbers(text), ['1 AC-12', '3 spec 226', '4 T186-04-05'])
  })

  test('テスト名、test.step の名前、テンプレート文字列、正規表現のリテラルの中の番号は見つけない', () => {
    const text = [
      "test('AC-12 注文できる', async ({ page }) => {",
      "  await test.step('DC-5 手順 1', async () => {})",
      '  const label = `AC-7-1 ${id}`',
      '  await expect(page).toHaveURL(/spec 3|T186-04-05/)',
      "  describe.each([['AC-9']])('T7-01-01 %s', () => {})",
      '})',
    ].join('\n')
    assert.deepEqual(numbers(text), [])
  })
})

describe('script の実行', () => {
  const script = fileURLToPath(new URL('./spec-numbers.mjs', import.meta.url))

  /**
   * 一時の Git のリポジトリにファイルを置いて、script を実行する。
   *
   * @param {Record<string, string>} files リポジトリのルートからのパスと内容
   * @returns {import('node:child_process').SpawnSyncReturns<string>} 実行の結果
   */
  function run(files) {
    const dir = mkdtempSync(path.join(tmpdir(), 'spec-numbers-'))
    const env = withoutGitEnv()
    try {
      spawnSync('git', ['init', '-q'], { cwd: dir, env })
      for (const [file, text] of Object.entries(files)) {
        mkdirSync(path.dirname(path.join(dir, file)), { recursive: true })
        writeFileSync(path.join(dir, file), text)
      }
      return spawnSync(process.execPath, [script], { cwd: dir, env, encoding: 'utf8' })
    } finally {
      rmSync(dir, { recursive: true, force: true })
    }
  }

  test('本番のコードは、コメントの外の番号も見つけ、ファイルと行を出して終了コード 1 で終わる', () => {
    const result = run({ 'frontend/store/src/lib/price.ts': "const ok = 1\nconst label = 'AC-12'\n" })
    assert.equal(result.status, 1, result.stdout)
    assert.match(result.stdout, /frontend\/store\/src\/lib\/price\.ts:2 AC-12/)
    assert.match(result.stdout, /spec の番号：1/)
  })

  test('本番のコード以外は、コメントの番号を見つけて終了コード 1 で終わる', () => {
    const result = run({ 'frontend/store/src/lib/price.test.ts': "// 上限（DC-5）\ntest('x', () => {})\n" })
    assert.equal(result.status, 1, result.stdout)
    assert.match(result.stdout, /price\.test\.ts:1 DC-5/)
  })

  test('本番のコード以外は、文字列の番号を見つけず、終了コード 0 で終わる', () => {
    const result = run({ 'frontend/store/src/lib/price.test.ts': "test('AC-12 合計を返す', () => {})\n" })
    assert.equal(result.status, 0, result.stdout)
    assert.match(result.stdout, /spec の番号：0/)
  })

  test('バックエンドのテスト、設定のファイル、script のコメントも対象にする', () => {
    const cases = [
      ['backend/ecsite/src/test/java/com/ecsite/FooTest.java', '// 上限（DC-5）\n'],
      ['knip.ts', '// 上限（DC-5）\n'],
      ['scripts/ci/foo.mjs', '// 上限（DC-5）\n'],
      ['scripts/ci/foo.sh', '# 上限（DC-5）\n'],
      ['backend/ecsite/gradle/libs.versions.toml', '# 上限（DC-5）\n'],
      ['backend/ecsite/gradle.properties', '# 上限（DC-5）\n'],
    ]
    for (const [file, text] of cases) {
      const result = run({ [file]: text })
      assert.equal(result.status, 1, `${file}：${result.stdout}`)
      assert.ok(result.stdout.includes(`${file}:1 DC-5`), `${file}：${result.stdout}`)
    }
  })

  test('対象のファイルが 0 件なら、理由を出して終了コード 2（環境の誤り）で終わる', () => {
    const result = run({ 'README.md': 'AC-12\n' })
    assert.equal(result.status, 2, result.stdout)
    assert.match(result.stdout, /1 件も見つからない/)
    assert.doesNotMatch(result.stdout, /spec の番号：/)
  })
})
