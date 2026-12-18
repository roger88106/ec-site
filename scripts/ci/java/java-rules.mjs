// バックエンドの書き方の規則のうち、ソースの文字で確認できるものを確認する（バックエンドの書き方の「他のモジュールは腐敗防止層で包む」「検査を抑えるとき」、バックエンドのテストの書き方の「テストのコードの重複」）。
// - 本番のソースで、列挙型の変換に name() を渡さない（valueOf(x.name())、fromValue(x.name())、Enum.valueOf(型, x.name())）。共通の変換のメソッドのファイルは除く。値を追加したときの写し忘れを、コンパイルで見つけられないため
// - 全てのソースセットで、@SuppressWarnings の直前の行に、理由を // のコメントで書く。間にある他の注釈の行は飛ばし、Javadoc だけでは違反にする
// - テストのソース（test、integrationTest、testFixtures）で、コメントの中の CPD-OFF と CPD-ON を、「// CPD-OFF <理由>」か「// CPD-ON」だけを書いた行にし、対にする。閉じない CPD-OFF、CPD-OFF のない CPD-ON、CPD-OFF の中の CPD-OFF は違反。
//   囲み忘れや閉じ忘れで、重複の検査（CPD）が見るコードの範囲が意図と変わらないようにするため
// - テストのソースで、@SuppressWarnings の値に CPD-START か CPD-END を書かない（大文字と小文字は区別しない）。PMD の CPD は、この 2 つの値でも範囲を検査から外すため。注釈の中の文字列だけを見る
//
// コメントの中は、@SuppressWarnings と name() の規則では読まない。この 2 つの規則は、クラスファイルに残らないもの（引数の式、ソースだけの注釈）を見るので、ArchUnit で書けない。
// 列挙型を名前の文字列から変換する場所は ArchUnit（EnumStringConversionTest）が、JSpecify 以外の Nullable は Checkstyle が確認する。
//
// 失敗したとき：名前の集合が同じ列挙は com.ecsite.common.conversion.EnumConversion.byName で、違う列挙は switch 式で変換する。@SuppressWarnings の直前の行に、なぜ抑えてよいかを // で書く。CPD-OFF は、「// CPD-OFF <理由>」だけを書いた行にする（CPD-OFF の前と後ろは半角の空白）。
// 範囲の終わりに「// CPD-ON」だけの行を書く。コードの後ろの行末、ブロックコメント、文の途中には書かない。
// 1 行に CPD-OFF と CPD-ON を 2 つ以上書かない（理由の文の中にも書かない）。
// 重複の検査を止めるときは、@SuppressWarnings の CPD-START・CPD-END でなく、// CPD-OFF と // CPD-ON を使う。
//
// 除外：name() の規則は、共通の変換のメソッドのファイル（ENUM_CONVERSION_FILE）だけを除く
//
// 使い方：node scripts/ci/java/java-rules.mjs（リポジトリのルートで）
import { readFileSync } from 'node:fs'
import { closingParen } from '../../shared/source/closing-paren.mjs'
import { exitIfNoFiles, listGitFiles } from '../../shared/git/git-files.mjs'
import { createLineLocator } from '../lib/source/line-number.mjs'
import { keepJavaComments, stripJavaComments } from '../../shared/source/strip-comments.mjs'

/** 本番のソース */
const MAIN_SOURCE = /^backend\/ecsite\/src\/main\/.*\.java$/

/** 名前で変換してよい共通の変換のメソッドのファイル（除外） */
const ENUM_CONVERSION_FILE = 'backend/ecsite/src/main/java/com/ecsite/common/conversion/EnumConversion.java'

/** 手で書いた全てのソース：本番、テスト、tools、errorprone（生成したコードは含まない） */
const JAVA_SOURCE = /^backend\/ecsite\/src\/(?:main|test|integrationTest|testFixtures|tools|errorprone)\/.*\.java$/

/** CPD-OFF と CPD-ON を検査するソース（テストのソースセット） */
const CPD_SOURCE = /^backend\/ecsite\/src\/(?:test|integrationTest|testFixtures)\/.*\.java$/

/** コメントの中の CPD-OFF と CPD-ON（大文字と小文字を区別しない） */
const CPD_MARKER = /CPD-(?:OFF|ON)/gi

/** CPD の語のどれか（語がないソースを早く返す判定に使う。大文字と小文字を区別しない） */
const CPD_ANY = /CPD-(?:OFF|ON|START|END)/i

/** 注釈の引数の中の、CPD の範囲を外す値（大文字と小文字を区別しない） */
const CPD_RANGE_VALUE = /CPD-(?:START|END)/i

/** Java の文字列のリテラル（エスケープを含む） */
const STRING_LITERAL = /"(?:[^"\\\r\n]|\\.)*"/g

/** 許可する形の、CPD-OFF・CPD-ON より前の部分（字下げと // と空白 1 つだけ） */
const CPD_LINE_HEAD = /^[ \t]*\/\/ $/

/** 列挙型の変換の呼び出しの開き括弧まで */
const ENUM_CALL = /\b(?:valueOf|fromValue)\(/g

/** 引数（コメントを空白にしたもの）が name() で終わる（x.name() と、列挙の中の受け手のない name()。getName() などは含まない） */
const ENDS_WITH_NAME = /(?:\.\s*|(?<![\w$]))name\(\s*\)\s*$/

/** @SuppressWarnings の注釈の始まり（行の途中も。@java.lang.SuppressWarnings も） */
const SUPPRESS_WARNINGS = /@\s*(?:java\s*\.\s*lang\s*\.\s*)?SuppressWarnings\b/g

/** 注釈の始まりと名前（@interface は注釈の宣言なので含まない） */
const ANNOTATION_NAME = /@\s*(?!interface\b)[A-Za-z_][\w.]*/g

/**
 * 列挙型の変換に name() を渡す呼び出しを探す。
 *
 * 改行やコメントを挟んだ呼び出しも見つけ、呼び出しの始まりの行を返す。
 *
 * @param {string} text ソース
 * @returns {{ line: number, text: string }[]} 見つけた行
 */
export function findEnumNameConversions(text) {
  const lines = text.split('\n')
  const lineOf = createLineLocator(text)
  const hits = []
  const blanked = stripJavaComments(text)
  for (const match of blanked.matchAll(ENUM_CALL)) {
    // 引数は、開き括弧から対応する閉じ括弧まで。引数の最後が name() のときだけ違反にする
    const open = match.index + match[0].length - 1
    const argument = blanked.slice(open + 1, closingParen(blanked, open, { regex: false }))
    if (!ENDS_WITH_NAME.test(argument)) continue
    const line = lineOf(match.index)
    hits.push({ line, text: lines[line - 1].trim() })
  }
  return hits
}

/**
 * 直前に理由の // のコメントがない @SuppressWarnings を探す。間にある他の注釈の行は飛ばす。Javadoc と /* *\/ のコメントだけでは理由にしない。
 *
 * @param {string} text ソース
 * @returns {{ line: number, text: string }[]} 見つけた行
 */
export function findUnexplainedSuppressWarnings(text) {
  const original = text.split('\n').map((line) => line.trim())
  const code = blankLiterals(text)
  const mask = annotationMask(code)
  const codeLines = code.split('\n')
  const offsets = []
  let offset = 0
  for (const line of codeLines) {
    offsets.push(offset)
    offset += line.length + 1
  }
  // 空でなく、空白でない字が全て注釈の範囲にある行（複数行の注釈の続きの行も）
  const isAnnotationOnly = (index) => {
    let seen = false
    for (let k = 0; k < codeLines[index].length; k += 1) {
      if (/\s/.test(codeLines[index][k])) continue
      if (!mask[offsets[index] + k]) return false
      seen = true
    }
    return seen
  }
  const lineOf = createLineLocator(text)
  const hits = []
  for (const match of code.matchAll(SUPPRESS_WARNINGS)) {
    const line = lineOf(match.index)
    let above = line - 2
    while (above >= 0 && isAnnotationOnly(above)) above -= 1
    const explained = above >= 0 && codeLines[above].trim() === '' && original[above].startsWith('//')
    if (!explained) hits.push({ line, text: original[line - 1] })
  }
  return hits
}

/**
 * コメント、文字列、文字、テキストブロックの中を空白にする（改行は残すので、位置と行番号は変わらない）。
 *
 * @param {string} text ソース
 * @returns {string} コードだけを残したソース
 */
function blankLiterals(text) {
  const source = stripJavaComments(text)
  const blank = (chunk) => chunk.replace(/[^\r\n]/g, ' ')
  let result = ''
  let i = 0
  while (i < source.length) {
    if (source.startsWith('"""', i)) {
      const end = source.indexOf('"""', i + 3)
      const stop = end < 0 ? source.length : end + 3
      result += blank(source.slice(i, stop))
      i = stop
    } else if (source[i] === '"' || source[i] === "'") {
      const quote = source[i]
      let j = i + 1
      while (j < source.length && source[j] !== quote && source[j] !== '\n') j += source[j] === '\\' ? 2 : 1
      const stop = Math.min(j + 1, source.length)
      result += blank(source.slice(i, stop))
      i = stop
    } else {
      result += source[i]
      i += 1
    }
  }
  return result
}

/**
 * 注釈（@名前 と、続く括弧の対応する閉じ括弧まで。入れ子も含む）の範囲の字に印を付ける。
 *
 * @param {string} code コードだけを残したソース
 * @returns {Uint8Array} 注釈の中の字が 1
 */
function annotationMask(code) {
  const mask = new Uint8Array(code.length)
  for (const match of code.matchAll(ANNOTATION_NAME)) {
    let end = match.index + match[0].length
    let probe = end
    while (probe < code.length && /\s/.test(code[probe])) probe += 1
    if (code[probe] === '(') {
      let depth = 0
      for (let k = probe; k < code.length; k += 1) {
        if (code[k] === '(') depth += 1
        else if (code[k] === ')') {
          depth -= 1
          if (depth === 0) {
            end = k + 1
            break
          }
        }
      }
    }
    mask.fill(1, match.index, end)
  }
  return mask
}

/**
 * @SuppressWarnings の理由を求める場所か。
 *
 * @param {string} file リポジトリのルートからのパス
 * @returns {boolean} 本番、テスト、tools、errorprone のソースなら true（生成したコードは含まない）
 */
export function isSuppressWarningsTarget(file) {
  return JAVA_SOURCE.test(file)
}

/**
 * 列挙型の変換に name() を渡すことを禁じる場所か。
 *
 * @param {string} file リポジトリのルートからのパス
 * @returns {boolean} 本番のソースで、共通の変換のメソッドのファイルでなければ true
 */
export function isEnumNameTarget(file) {
  return MAIN_SOURCE.test(file) && file !== ENUM_CONVERSION_FILE
}

/**
 * CPD-OFF と CPD-ON の違反を探す。
 *
 * @param {string} text ソース
 * @returns {{ line: number, text: string, kind: string }[]} 見つけた行
 */
export function findCpdMarkerViolations(text) {
  // ほとんどのソースには CPD の語がないので、ないときは読む処理を省く
  if (text.search(CPD_ANY) < 0) return []
  return [...findCommentMarkerViolations(text), ...findCpdRangeSuppressions(text)].sort((a, b) => a.line - b.line)
}

/**
 * @SuppressWarnings の値に CPD-START か CPD-END がある注釈を探す。
 *
 * 注釈の引数の中の文字列だけを見る。注釈の外の文字列とコメントは見ない。
 * 1 つの値、波括弧の並び、value = の形、改行を挟んだ形、@java.lang.SuppressWarnings の形を見つける。
 *
 * @param {string} text ソース
 * @returns {{ line: number, text: string, kind: string }[]} 見つけた行（注釈の始まりの行）
 */
function findCpdRangeSuppressions(text) {
  const code = stripJavaComments(text)
  const lines = text.split('\n')
  const lineOf = createLineLocator(text)
  const hits = []
  for (const match of code.matchAll(SUPPRESS_WARNINGS)) {
    let open = match.index + match[0].length
    while (open < code.length && /\s/.test(code[open])) open += 1
    if (code[open] !== '(') continue
    const argument = code.slice(open + 1, closingParen(code, open, { regex: false }))
    const values = argument.match(STRING_LITERAL) ?? []
    if (!values.some((value) => CPD_RANGE_VALUE.test(value))) continue
    const line = lineOf(match.index)
    const kind = '@SuppressWarnings の CPD-START・CPD-END で、注釈で重複の検査を止めている'
    hits.push({ line, text: lines[line - 1].replace(/\r$/, '').trim(), kind })
  }
  return hits
}

/**
 * コメントの中の CPD-OFF と CPD-ON の違反を探す。
 *
 * @param {string} text ソース
 * @returns {{ line: number, text: string, kind: string }[]} 見つけた行
 */
function findCommentMarkerViolations(text) {
  if (text.search(CPD_MARKER) < 0) return []
  const lineOf = createLineLocator(text)
  const hits = []
  const items = []
  let lastLine = 0
  for (const match of keepJavaComments(text).matchAll(CPD_MARKER)) {
    const line = lineOf(match.index)
    const lineStart = text.lastIndexOf('\n', match.index - 1) + 1
    const lineEnd = text.indexOf('\n', match.index)
    const lineText = text.slice(lineStart, lineEnd < 0 ? text.length : lineEnd).replace(/\r$/, '')
    const column = match.index - lineStart
    const fail = (kind) => hits.push({ line, text: lineText.trim(), kind })
    if (line === lastLine) {
      fail('1 行に CPD-OFF・CPD-ON を 2 つ以上書かない')
      continue
    }
    lastLine = line
    const rest = lineText.slice(column + match[0].length)
    const allowedHead = CPD_LINE_HEAD.test(lineText.slice(0, column)) && isLineComment(text, match.index, lineStart + column - 3)
    const kind = match[0] === 'CPD-OFF' ? 'OFF' : match[0] === 'CPD-ON' ? 'ON' : ''
    const allowedRest = kind === 'OFF' ? rest === '' || rest.startsWith(' ') : kind === 'ON' && rest.trim() === ''
    if (!allowedHead || !allowedRest) {
      fail('許可する形（行にコメントだけの // CPD-OFF <理由> と // CPD-ON）でない')
      continue
    }
    if (kind === 'OFF' && rest.trim() === '') {
      fail('CPD-OFF に理由がない')
      continue
    }
    items.push({ kind, line, text: lineText.trim() })
  }
  let open = null
  for (const item of items) {
    if (item.kind === 'OFF') {
      if (open) hits.push({ line: item.line, text: item.text, kind: 'CPD-OFF の中に CPD-OFF がある' })
      else open = item
    } else if (open) open = null
    else hits.push({ line: item.line, text: item.text, kind: 'CPD-OFF のない CPD-ON' })
  }
  if (open) hits.push({ line: open.line, text: open.text, kind: 'CPD-ON で閉じない CPD-OFF' })
  return hits.sort((a, b) => a.line - b.line)
}

/**
 * 行頭（字下げの後）にある // が、行コメントの始まりか（ブロックコメントや Javadoc の中の // でないか）。
 *
 * // を、コメントでない字に置き換えて読み直す。行コメントなら、その後ろがコメントでなくなる。ブロックコメントの中なら、後ろはコメントのまま残る。
 *
 * @param {string} text ソース
 * @param {number} index CPD-OFF・CPD-ON の始まりの位置
 * @param {number} slashes // の位置
 * @returns {boolean} 行コメントの始まりなら true
 */
function isLineComment(text, index, slashes) {
  const probe = `${text.slice(0, slashes)}ab${text.slice(slashes + 2)}`
  return keepJavaComments(probe)[index] === ' '
}

/**
 * CPD-OFF と CPD-ON を検査する場所か。
 *
 * @param {string} file リポジトリのルートからのパス
 * @returns {boolean} test、integrationTest、testFixtures の .java なら true
 */
export function isCpdMarkerTarget(file) {
  return CPD_SOURCE.test(file)
}

if (import.meta.main) {
  const files = listGitFiles().filter((file) => isSuppressWarningsTarget(file))
  exitIfNoFiles(files, 'Java の規則の対象のファイル')
  exitIfNoFiles(files.filter((file) => isCpdMarkerTarget(file)), 'CPD-OFF の対象のファイル')
  let count = 0
  const report = (file, hits, message) => {
    for (const hit of hits) {
      console.log(`${file}:${hit.line} ${hit.kind ?? message}：${hit.text}`)
      count += 1
    }
  }
  for (const file of files) {
    const text = readFileSync(file, 'utf8')
    report(file, findUnexplainedSuppressWarnings(text), '@SuppressWarnings の直前の行に、理由の // のコメントを書く')
    if (isCpdMarkerTarget(file)) report(file, findCpdMarkerViolations(text), '')
    if (!isEnumNameTarget(file)) continue
    report(file, findEnumNameConversions(text), '列挙型の変換に name() を渡す')
  }
  console.log(`バックエンドの書き方とテストの書き方の違反：${count}`)
  process.exit(count ? 1 : 0)
}
