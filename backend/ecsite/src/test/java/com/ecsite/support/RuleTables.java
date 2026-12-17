package com.ecsite.support;

import com.ecsite.contract.Contracts;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * 規則の文書の表の読み取り
 *
 * <p>文書の表を、節の見出しの名前と表の見出しの行で選んで読む。構成の検査が、一覧と文書の表を照合するときに使う。
 */
public final class RuleTables {

    /**
     * バックエンドの書き方
     *
     * <p>Gradle が system property で渡すリポジトリのルートから読む。
     */
    private static final Path RULES_BACKEND_CODING = Contracts.path("docs/05-開発規則/backend-coding.md");

    /**
     * バッククォートで囲んだ 1 つの名前のセル
     */
    private static final Pattern NAME_CELL = Pattern.compile("^`([^`]+)`$");

    /**
     * 表の行のセルの区切り（{@code \|} は区切りにしない）
     */
    private static final Pattern CELL_SEPARATOR = Pattern.compile("(?<!\\\\)\\|");

    /**
     * 表の区切りの行（{@code |---|---|} の形）
     */
    private static final Pattern SEPARATOR_ROW = Pattern.compile("^\\|[\\s:|-]+\\|\\s*$");

    /**
     * インスタンスを作らない。
     */
    private RuleTables() {
    }

    /**
     * バックエンドの書き方の行を読む。
     *
     * @return 文書の行
     * @throws UncheckedIOException 読めないとき
     */
    public static List<String> backendCodingLines() {
        try {
            return Files.readAllLines(RULES_BACKEND_CODING, StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /**
     * 節の中で、見出しの行が一致する最初の表の行を読む。
     *
     * <p>見出しの名前で節を探し（番号は問わない）、次の見出しまでの間で、見出しの行の列の名前が全て一致する最初の表だけを読む。
     * 表の外の本文は読まない。名前の列は、バッククォートで囲んだ 1 つの名前の形でなければ、行を示して失敗にし、読み飛ばさない。
     *
     * @param lines       文書の行
     * @param sectionName 節の見出しの名前
     * @param header      表の見出しの行の、全ての列の名前
     * @param nameColumns 名前の列の数（先頭から数える）
     * @return 行ごとの列の値（名前の列はバッククォートを除く。ほかの列はそのまま）
     * @throws IllegalStateException 次のとき。
     *                               節か表が見つからない。行が 0 件。名前の列が名前の形でない行がある。
     *                               セルの数が見出しの行と違う行か、空のセルがある行がある。
     *                               表の最後の行の直後に、空行でも見出しでもない行が続く（字下げした行と、先頭の {@code |} を省いた行）。
     */
    public static List<List<String>> read(List<String> lines, String sectionName, List<String> header, int nameColumns) {
        Pattern heading = Pattern.compile("^#{1,6} (?:[\\d.]+\\s+)?" + Pattern.quote(sectionName) + "\\s*$");
        List<String> section = section(lines, heading);
        if (section == null) {
            throw new IllegalStateException("節が見つからない: " + sectionName);
        }
        List<String> table = firstTable(section, header);
        if (table == null) {
            throw new IllegalStateException("表が見つからない: " + sectionName + " の見出しの行 " + header);
        }
        List<List<String>> rows = new ArrayList<>();
        for (String line : table) {
            rows.add(parseRow(line, nameColumns, header.size()));
        }
        if (rows.isEmpty()) {
            throw new IllegalStateException("表の行が 0 件: " + sectionName + " の見出しの行 " + header);
        }
        return rows;
    }

    /**
     * バックエンドの書き方の「標準の構成」にある、例外の表の行を読む。
     *
     * <p>表は見出しの行（{@code <1 列目の名前> | 置き場所 | 例外の理由}）で選ぶ。
     *
     * @param firstColumn 表の 1 列目の名前（{@code 呼び出し元}、{@code クラス}）
     * @return 行ごとの列の値（1 列目がクラスの名前、2 列目が置き場所、3 列目が理由）
     */
    public static List<List<String>> standardStructureExceptions(String firstColumn) {
        return read(backendCodingLines(), "標準の構成", List.of(firstColumn, "置き場所", "例外の理由"), 2);
    }

    /**
     * パッケージの名前を、表に書く形にする。
     *
     * @param packageName パッケージの名前
     * @return {@code com.ecsite.} と、モジュールの {@code module.} を除いた名前
     */
    public static String tableName(String packageName) {
        String name = packageName.startsWith("com.ecsite.") ? packageName.substring("com.ecsite.".length()) : packageName;
        return name.startsWith("module.") ? name.substring("module.".length()) : name;
    }

    /**
     * パッケージの名前を、表の置き場所の書き方にする。
     *
     * @param packageName パッケージの名前
     * @return {@link #tableName(String)} の {@code .} を {@code /} に変え、末尾に {@code /} を付けた形（例：{@code member/api/}）
     */
    public static String placement(String packageName) {
        return tableName(packageName).replace('.', '/') + "/";
    }

    /**
     * 例外の一覧と、表の行の食い違いを返す。
     *
     * <p>クラスの単純名と置き場所の組で、完全に一致するかを比べる。行の順は問わない。
     *
     * @param classNames 一覧のクラスの完全修飾名
     * @param rows       表の行（1 列目がクラスの名前、2 列目が置き場所）
     * @return 食い違いの説明（説明の順）。一覧だけにある組、表だけにある組
     */
    public static List<String> exceptionMismatches(Collection<String> classNames, List<List<String>> rows) {
        Set<String> listed = classNames.stream()
                .map(RuleTables::listedEntry)
                .collect(Collectors.toCollection(TreeSet::new));
        Set<String> tabled = rows.stream()
                .map(row -> entry(row.get(0), row.get(1)))
                .collect(Collectors.toCollection(TreeSet::new));
        List<String> mismatches = new ArrayList<>();
        listed.stream().filter(entry -> !tabled.contains(entry)).forEach(entry -> mismatches.add("一覧だけにある: " + entry));
        tabled.stream().filter(entry -> !listed.contains(entry)).forEach(entry -> mismatches.add("表だけにある: " + entry));
        return mismatches;
    }

    /**
     * 一覧のクラスの完全修飾名を、照合に使う「単純名（置き場所）」の形にする。
     */
    private static String listedEntry(String className) {
        int dot = className.lastIndexOf('.');
        return entry(className.substring(dot + 1), placement(className.substring(0, dot)));
    }

    /**
     * クラスの単純名と置き場所を、照合に使う「単純名（置き場所）」の形にする。
     */
    private static String entry(String simpleName, String placement) {
        return simpleName + "（" + placement + "）";
    }

    /**
     * 見出しが一致する節の、見出しの次の行から次の見出しの前までを返す。
     *
     * @return 節の行。見つからないときは null
     */
    private static List<String> section(List<String> lines, Pattern heading) {
        List<String> section = null;
        for (String line : lines) {
            if (line.startsWith("#")) {
                if (section != null) {
                    break;
                }
                if (heading.matcher(line).matches()) {
                    section = new ArrayList<>();
                }
            } else if (section != null) {
                section.add(line);
            }
        }
        return section;
    }

    /**
     * 節の中で、見出しの行が一致する最初の表の、見出しと区切りを除いた行を返す。
     *
     * @return 表の行。見つからないときは null
     */
    private static List<String> firstTable(List<String> section, List<String> header) {
        int index = 0;
        while (index < section.size()) {
            if (!section.get(index).startsWith("|")) {
                index++;
                continue;
            }
            int end = index;
            while (end < section.size() && section.get(end).startsWith("|")) {
                end++;
            }
            List<String> table = section.subList(index, end);
            if (splitCells(table.get(0)).equals(header)) {
                if (end < section.size() && !section.get(end).isBlank()) {
                    throw new IllegalStateException("表の直後に、空行でも見出しでもない行が続く（字下げした行か、先頭の | を省いた行）: " + section.get(end));
                }
                int bodyStart = table.size() > 1 && SEPARATOR_ROW.matcher(table.get(1)).matches() ? 2 : 1;
                return table.subList(bodyStart, table.size());
            }
            index = end;
        }
        return null;
    }

    /**
     * 表の 1 行を、前後の空白を除いたセルに分ける。
     */
    private static List<String> splitCells(String line) {
        String trimmed = line.strip();
        String inner = trimmed.substring(1, trimmed.endsWith("|") && trimmed.length() > 1 ? trimmed.length() - 1 : trimmed.length());
        return CELL_SEPARATOR.splitAsStream(inner).map(String::strip).toList();
    }

    /**
     * 表の 1 行をセルに分け、名前の列のバッククォートを除く。
     * セルの数が見出しの行と違うとき、空のセルがあるとき、名前の形でないときは、行を示して失敗にする。
     */
    private static List<String> parseRow(String line, int nameColumns, int columns) {
        List<String> cells = new ArrayList<>(splitCells(line));
        if (cells.size() != columns) {
            throw new IllegalStateException("セルの数が見出しの行（" + columns + " 列）と違う行: " + line);
        }
        if (cells.stream().anyMatch(String::isEmpty)) {
            throw new IllegalStateException("空のセルがある行: " + line);
        }
        for (int column = 0; column < nameColumns; column++) {
            Matcher name = NAME_CELL.matcher(cells.get(column));
            if (!name.matches()) {
                throw new IllegalStateException("名前の列が、バッククォートで囲んだ 1 つの名前でない行: " + line);
            }
            cells.set(column, name.group(1));
        }
        return cells;
    }
}
