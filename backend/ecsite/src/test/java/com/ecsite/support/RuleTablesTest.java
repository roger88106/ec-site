package com.ecsite.support;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * 規則の文書の表の補助 {@link RuleTables} の検証
 *
 * <p>表の読み取りと、例外の一覧と表の照合を対象にする。文書の行は短い例を直接書く。
 */
class RuleTablesTest {

    // ============================== 定数 ==============================

    /**
     * 例外の表の見出しの行の列
     */
    private static final List<String> EXCEPTION_HEADER = List.of("呼び出し元", "置き場所", "例外の理由");

    /**
     * 例外の表の節の見出しの名前
     */
    private static final String SECTION = "標準の構成";

    @Nested
    @DisplayName("表の読み取り")
    class Reading {

        @Test
        @DisplayName("名前の 2 列を、バッククォートを除いて返し、理由の列はそのまま返す")
        void twoNameColumnsAreReturnedWithoutBackticks() {
            // 準備：2 列の名前と理由の列を持つ表
            List<String> lines = List.of(
                    "### 1.1 標準の構成", "",
                    "| 呼び出し元 | 置き場所 | 例外の理由 |", "|---|---|---|",
                    "| `MeController` | `config/security/` | 理由 |");

            // 操作と確認：行ごとの列の値
            assertThat(RuleTables.read(lines, SECTION, EXCEPTION_HEADER, 2))
                    .containsExactly(List.of("MeController", "config/security/", "理由"));
        }

        @Test
        @DisplayName("名前の列が 1 列の表は、1 列目だけをバッククォートの名前として読む")
        void singleNameColumnIsRead() {
            // 準備：2 列目の理由にバッククォートがある表
            List<String> lines = List.of(
                    "### パッケージの大きさ", "| パッケージ | 分けない理由 |", "|---|---|",
                    "| `config.security` | `x` と `y` を使う |");

            // 操作と確認：1 列目だけを名前として外し、理由はそのまま
            assertThat(RuleTables.read(lines, "パッケージの大きさ", List.of("パッケージ", "分けない理由"), 1))
                    .containsExactly(List.of("config.security", "`x` と `y` を使う"));
        }

        @Test
        @DisplayName("節の中で見出しの行が一致しない表は飛ばして、一致する最初の表を読む")
        void tableWithOtherHeaderIsSkipped() {
            // 準備：節の中に、見出しの行が違う表と一致する表が続く
            List<String> lines = List.of(
                    "### 標準の構成",
                    "| 別の表 | 列 |", "|---|---|", "| `X` | `a/` |",
                    "本文",
                    "| 呼び出し元 | 置き場所 | 例外の理由 |", "|---|---|---|", "| `A` | `b/` | 理由 |");

            // 操作と確認：一致する表の行だけ
            assertThat(RuleTables.read(lines, SECTION, EXCEPTION_HEADER, 2)).containsExactly(List.of("A", "b/", "理由"));
        }

        @Test
        @DisplayName("表の外の本文にあるクラスの名前は読まない")
        void textOutsideTableIsNotRead() {
            // 準備：表の前後の本文に、バッククォートで囲んだ名前がある
            List<String> lines = List.of(
                    "### 標準の構成", "本文に `Outside` と `x/` がある",
                    "| 呼び出し元 | 置き場所 | 例外の理由 |", "|---|---|---|", "| `A` | `b/` | 理由 |",
                    "", "| `After` | `c/` | 後の本文 |");

            // 操作と確認：表の行だけ
            assertThat(RuleTables.read(lines, SECTION, EXCEPTION_HEADER, 2)).containsExactly(List.of("A", "b/", "理由"));
        }

        @Test
        @DisplayName("理由のセルにあるクラスの名前は読まない")
        void namesInReasonCellAreNotRead() {
            // 準備：理由のセルにバッククォートで囲んだクラスの名前がある
            List<String> lines = List.of(
                    "### 標準の構成",
                    "| 呼び出し元 | 置き場所 | 例外の理由 |", "|---|---|---|", "| `A` | `b/` | `Other` を使う |");

            // 操作と確認：名前は 1 列目だけ
            assertThat(RuleTables.read(lines, SECTION, EXCEPTION_HEADER, 2))
                    .extracting(row -> row.get(0)).containsExactly("A");
        }

        @Test
        @DisplayName("1 つのセルに 2 つのクラスを書いた行は、行を示して失敗にする")
        void rowWithTwoNamesInOneCellFails() {
            // 準備：1 列目に 2 つのクラスを書いた行
            List<String> lines = List.of(
                    "### 標準の構成",
                    "| 呼び出し元 | 置き場所 | 例外の理由 |", "|---|---|---|", "| `A`・`B` | `b/` | 理由 |");

            // 操作と確認：行の内容を示して失敗
            assertThatThrownBy(() -> RuleTables.read(lines, SECTION, EXCEPTION_HEADER, 2))
                    .isInstanceOf(IllegalStateException.class).hasMessageContaining("`A`・`B`");
        }

        @Test
        @DisplayName("バッククォートのない名前の行は、行を示して失敗にする")
        void rowWithoutBackticksFails() {
            // 準備：2 列目にバッククォートがない行
            List<String> lines = List.of(
                    "### 標準の構成",
                    "| 呼び出し元 | 置き場所 | 例外の理由 |", "|---|---|---|", "| `A` | b/ | 理由 |");

            // 操作と確認：行の内容を示して失敗
            assertThatThrownBy(() -> RuleTables.read(lines, SECTION, EXCEPTION_HEADER, 2))
                    .isInstanceOf(IllegalStateException.class).hasMessageContaining("| `A` | b/ | 理由 |");
        }

        @Test
        @DisplayName("表が見つからないときは失敗にする")
        void missingTableFails() {
            // 準備：節はあるが、見出しの行が一致する表がない
            List<String> lines = List.of("### 標準の構成", "| 別の表 | 列 |", "|---|---|", "| `X` | `a/` |");

            // 操作と確認：失敗
            assertThatThrownBy(() -> RuleTables.read(lines, SECTION, EXCEPTION_HEADER, 2))
                    .isInstanceOf(IllegalStateException.class).hasMessageContaining("表が見つからない");
        }

        @Test
        @DisplayName("節が見つからないときは失敗にする")
        void missingSectionFails() {
            // 準備：別の節にだけ表がある
            List<String> lines = List.of(
                    "### 別の節",
                    "| 呼び出し元 | 置き場所 | 例外の理由 |", "|---|---|---|", "| `A` | `b/` | 理由 |");

            // 操作と確認：失敗
            assertThatThrownBy(() -> RuleTables.read(lines, SECTION, EXCEPTION_HEADER, 2))
                    .isInstanceOf(IllegalStateException.class).hasMessageContaining("節が見つからない");
        }

        @Test
        @DisplayName("行が 0 件の表は失敗にする")
        void tableWithoutRowsFails() {
            // 準備：見出しの行と区切りの行だけの表
            List<String> lines = List.of("### 標準の構成", "| 呼び出し元 | 置き場所 | 例外の理由 |", "|---|---|---|");

            // 操作と確認：失敗
            assertThatThrownBy(() -> RuleTables.read(lines, SECTION, EXCEPTION_HEADER, 2))
                    .isInstanceOf(IllegalStateException.class).hasMessageContaining("表の行が 0 件");
        }
    }

    @Nested
    @DisplayName("パッケージの名前の変換")
    class Names {

        @Test
        @DisplayName("com.ecsite. とモジュールの module. を除く")
        void tableNameDropsPrefixes() {
            // 操作と確認：モジュールのパッケージと、モジュールでないパッケージ
            assertThat(RuleTables.tableName("com.ecsite.module.order.application")).isEqualTo("order.application");
            assertThat(RuleTables.tableName("com.ecsite.config.security")).isEqualTo("config.security");
        }

        @Test
        @DisplayName("置き場所は、モジュールの行は module/ を省き、モジュールでない行は config/security/ の形で書く")
        void placementOmitsModuleSegment() {
            // 操作と確認：モジュールの api、モジュールでない config、入れ子の深い mock
            assertThat(RuleTables.placement("com.ecsite.module.member.api")).isEqualTo("member/api/");
            assertThat(RuleTables.placement("com.ecsite.config.security")).isEqualTo("config/security/");
            assertThat(RuleTables.placement("com.ecsite.module.shipping.infrastructure.mock"))
                    .isEqualTo("shipping/infrastructure/mock/");
        }
    }

    @Nested
    @DisplayName("例外の一覧と表の照合")
    class Matching {

        private static final List<List<String>> TABLE = List.of(
                List.of("CurrentMemberIds", "member/api/", "理由"),
                List.of("MeController", "config/security/", "理由"));

        @Test
        @DisplayName("一覧と表が同じなら、行の順が違っても食い違いはない")
        void sameEntriesInDifferentOrderMatch() {
            // 操作と確認：一覧の順だけが表と違う
            assertThat(RuleTables.exceptionMismatches(
                    List.of("com.ecsite.config.security.MeController", "com.ecsite.module.member.api.CurrentMemberIds"), TABLE))
                    .isEmpty();
        }

        @Test
        @DisplayName("一覧だけにあるクラスは、一覧だけにあると示す")
        void classOnlyInListIsReported() {
            // 操作と確認：表にないクラスが一覧にある
            assertThat(RuleTables.exceptionMismatches(
                    List.of("com.ecsite.config.security.MeController", "com.ecsite.module.member.api.CurrentMemberIds",
                            "com.ecsite.module.order.api.Extra"), TABLE))
                    .containsExactly("一覧だけにある: Extra（order/api/）");
        }

        @Test
        @DisplayName("表だけにあるクラスは、表だけにあると示す")
        void classOnlyInTableIsReported() {
            // 操作と確認：一覧にないクラスが表にある
            assertThat(RuleTables.exceptionMismatches(List.of("com.ecsite.config.security.MeController"), TABLE))
                    .containsExactly("表だけにある: CurrentMemberIds（member/api/）");
        }

        @Test
        @DisplayName("置き場所の違う行は、両方の側の食い違いとして示す")
        void differentPlacementIsReportedOnBothSides() {
            // 操作と確認：クラスの名前は同じで、パッケージが違う
            assertThat(RuleTables.exceptionMismatches(
                    List.of("com.ecsite.config.security.MeController", "com.ecsite.module.order.api.CurrentMemberIds"), TABLE))
                    .containsExactlyInAnyOrder(
                            "一覧だけにある: CurrentMemberIds（order/api/）", "表だけにある: CurrentMemberIds（member/api/）");
        }

        @Test
        @DisplayName("置き場所の一部だけが合う行は、一致とみなさない")
        void partialPlacementDoesNotMatch() {
            // 準備：表の置き場所が、一覧のパッケージの後ろの部分だけ
            List<List<String>> table = List.of(List.of("MockShipmentQuery", "infrastructure/mock/", "理由"));

            // 操作と確認：完全な一致でないので、両方の側の食い違い
            assertThat(RuleTables.exceptionMismatches(
                    List.of("com.ecsite.module.shipping.infrastructure.mock.MockShipmentQuery"), table))
                    .containsExactlyInAnyOrder(
                            "一覧だけにある: MockShipmentQuery（shipping/infrastructure/mock/）",
                            "表だけにある: MockShipmentQuery（infrastructure/mock/）");
        }
    }
}
