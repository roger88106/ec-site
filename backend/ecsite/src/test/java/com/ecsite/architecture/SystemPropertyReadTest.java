package com.ecsite.architecture;

import com.ecsite.architecture.sample.systemproperty.ReadsAsAllowedClass;
import com.ecsite.architecture.sample.systemproperty.ReadsOtherProperties;
import com.ecsite.architecture.sample.systemproperty.ReadsSystemProperties;
import com.ecsite.support.ProductionClasses;
import com.ecsite.support.TestCodeClasses;
import com.tngtech.archunit.core.domain.JavaAccess;
import com.tngtech.archunit.core.domain.JavaClass;
import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

import java.util.Collections;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.params.provider.Arguments.arguments;

/**
 * system property を読む場所の検査
 *
 * <p>根拠はバックエンドのテストの書き方の「単体テストの補助」の system property の注。
 * テストのクラスは、{@link #ALLOWED} のクラス以外で system property を読まない。
 * 読む呼び出しは、{@code System.getProperty}、{@code System.getProperties}、{@code Integer.getInteger}、{@code Long.getLong}。
 * {@code Boolean.getBoolean} は、設定の値を読むのでなく、切り替えに使うので対象にしない。
 *
 * <p>{@link #ALLOWED} のクラスは、契約の置き場所とは別の、Gradle が渡す値を読む。
 * 契約の置き場所は {@code Contracts}（{@code src/testFixtures}）が読み、この検査の読む範囲の外にある。
 */
class SystemPropertyReadTest {

    // ============================== 定数 ==============================

    /**
     * system property を読んでよいクラス（入れ子のクラスを含む）の名前
     *
     * <p>統合テストのクラスは単体テストから参照できないので、名前の文字列で書く。
     */
    private static final Set<String> ALLOWED = Set.of(
            SchemaOwnershipTest.class.getName(),
            TestCodeClasses.class.getName(),
            "com.ecsite.module.region.api.RegionApiTest",
            "com.ecsite.config.ProductionJarStartupTest");

    /**
     * 読む呼び出しとして扱う、クラスの名前と、メソッドの名前
     */
    private static final List<List<String>> READERS = List.of(
            List.of(System.class.getName(), "getProperty"),
            List.of(System.class.getName(), "getProperties"),
            List.of(Integer.class.getName(), "getInteger"),
            List.of(Long.class.getName(), "getLong"));

    // ============================== テスト ==============================

    @Test
    @DisplayName("許可の一覧のクラスの外のテストのクラスは、system property を読まない")
    void onlyAllowedClassesReadSystemProperties() {
        // 準備：調べるテストのクラスが 1 件以上ある
        ProductionClasses.requireNotEmpty(TestCodeClasses.all().stream().toList(), "テストのクラス");

        // 操作と確認：許可の一覧のクラスの外に、読むクラスがない
        assertThat(violations(TestCodeClasses.all(), ALLOWED)).isEmpty();
    }

    @Test
    @DisplayName("許可の一覧のクラスは、どれも今も system property を読んでいる")
    void allowedClassesStillReadSystemProperties() {
        // 操作：許可の一覧を空にして当てたときに、読むクラスとして見つかる外側のクラスの名前
        Set<String> readers = reads(TestCodeClasses.all(), Set.of())
                .map(access -> ProductionClasses.outermostName(access.getOriginOwner()))
                .collect(Collectors.toSet());

        // 確認：許可の一覧の全てのクラスが、読むクラスとして見つかる
        assertThat(readers).containsAll(ALLOWED);
    }

    @ParameterizedTest(name = "「{0}」")
    @MethodSource("readExamples")
    @DisplayName("規則は、system property を読む例に当たる")
    void ruleMatchesRead(String label, String origin, String call, int count) {
        // 準備：system property を読む例（入れ子のクラスを含む）
        var examples = new ClassFileImporter().importClasses(
                ReadsSystemProperties.class, ReadsSystemProperties.Inner.class);

        // 操作：許可の一覧を空にして規則を当てる
        List<String> violations = violations(examples, Set.of());

        // 確認：例の場所から、読む呼び出しを期待の数だけ見つける
        assertThat(Collections.frequency(violations, origin + " -> " + call)).as(label).isEqualTo(count);
    }

    @Test
    @DisplayName("規則は、読む例の見つけた数が期待と合い、他の呼び出しは違反にしない")
    void ruleMatchesNoMoreThanReads() {
        // 準備：system property を読む例
        var examples = new ClassFileImporter().importClasses(
                ReadsSystemProperties.class, ReadsSystemProperties.Inner.class);

        // 操作と確認：読む呼び出しが、見つけた数だけある（getProperty 7、getProperties 1、getInteger 3、getLong 3）
        assertThat(violations(examples, Set.of())).hasSize(14);
    }

    @ParameterizedTest(name = "「{0}」")
    @MethodSource("otherExamples")
    @DisplayName("規則は、system property でない値を読む例には当たらない")
    void ruleDoesNotMatchOtherReads(String label, String method) {
        // 準備：system property でない値を読む例
        var examples = new ClassFileImporter().importClasses(ReadsOtherProperties.class);

        // 操作：許可の一覧を空にして規則を当てる
        List<String> violations = violations(examples, Set.of());

        // 確認：例のメソッドがあり、違反にならない
        assertThat(examples.get(ReadsOtherProperties.class).getMethods()).as(label).anyMatch(declared -> declared.getName().equals(method));
        assertThat(violations).isEmpty();
    }

    @Test
    @DisplayName("規則は、許可の一覧のクラスと、その入れ子のクラスには当たらない")
    void ruleDoesNotMatchAllowedClass() {
        // 準備：読む例（入れ子のクラスを含む）と、その外側のクラスだけを入れた許可の一覧
        var examples = new ClassFileImporter().importClasses(ReadsAsAllowedClass.class, ReadsAsAllowedClass.Inner.class);
        Set<String> allowed = Set.of(ReadsAsAllowedClass.class.getName());

        // 操作と確認：許可の一覧に入れないと 2 件が違反になり、入れると違反にならない
        assertThat(violations(examples, Set.of())).hasSize(2);
        assertThat(violations(examples, allowed)).isEmpty();
    }

    // ============================== 準備の補助 ==============================

    /**
     * 規則に当たる例（system property を読む）を返す。
     *
     * @return 例の説明、読む場所、読む呼び出し、見つかる数
     */
    static Stream<Arguments> readExamples() {
        var owner = "ReadsSystemProperties";
        return Stream.of(
                arguments("System.getProperty の呼び出し", owner + ".get", "System.getProperty", 1),
                arguments("既定値のある System.getProperty", owner + ".getWithDefault", "System.getProperty", 1),
                arguments("System.getProperties の呼び出し", owner + ".getAll", "System.getProperties", 1),
                arguments("Integer.getInteger の全ての形", owner + ".integers", "Integer.getInteger", 3),
                arguments("Long.getLong の全ての形", owner + ".longs", "Long.getLong", 3),
                arguments("メソッド参照", owner + ".reference", "System.getProperty", 1),
                arguments("ラムダの中", owner + ".lambda", "System.getProperty", 1),
                arguments("static の項目の初期化", owner + ".<clinit>", "System.getProperty", 1),
                arguments("入れ子のクラスの中", owner + "$Inner.get", "System.getProperty", 1),
                arguments("入れ子のクラスの static の項目の初期化", owner + "$Inner.<clinit>", "System.getProperty", 1));
    }

    /**
     * 規則に当たらない例（system property でない値を読む）を返す。
     *
     * @return 例の説明と、例のメソッドの名前
     */
    static Stream<Arguments> otherExamples() {
        return Stream.of(
                arguments("Boolean.getBoolean", "flag"),
                arguments("java.util.Properties の getProperty", "fromProperties"),
                arguments("Spring の Environment の getProperty", "fromEnvironment"),
                arguments("Spring の PropertySource の getProperty", "fromSource"));
    }

    // ============================== 規則の補助 ==============================

    /**
     * 許可の一覧の外で、system property を読む呼び出しとメソッド参照を返す。
     *
     * @param classes 調べるクラス
     * @param allowed 読んでよいクラス（入れ子のクラスを含む）の名前
     * @return 呼び出す場所と、読む呼び出し（名前の順。同じ呼び出しも数える）。ラムダの中は、場所の名前を lambda にする
     */
    private static List<String> violations(JavaClasses classes, Set<String> allowed) {
        return reads(classes, allowed)
                .map(access -> simpleName(access.getOriginOwner()) + "." + originName(access)
                        + " -> " + access.getTargetOwner().getSimpleName() + "." + access.getName())
                .sorted()
                .toList();
    }

    /**
     * 許可の一覧の外で、system property を読む呼び出しとメソッド参照を返す。
     *
     * @param classes 調べるクラス
     * @param allowed 読んでよいクラス（入れ子のクラスを含む）の名前
     * @return 読む呼び出しとメソッド参照
     */
    private static Stream<JavaAccess<?>> reads(JavaClasses classes, Set<String> allowed) {
        return classes.stream()
                .filter(javaClass -> !allowed.contains(ProductionClasses.outermostName(javaClass)))
                .flatMap(javaClass -> Stream.<JavaAccess<?>>concat(
                        javaClass.getMethodCallsFromSelf().stream(), javaClass.getMethodReferencesFromSelf().stream()))
                .filter(SystemPropertyReadTest::readsSystemProperty);
    }

    /**
     * system property を読む呼び出しかを返す。
     *
     * @param access 呼び出しかメソッド参照
     * @return {@link #READERS} の呼び出しなら true
     */
    private static boolean readsSystemProperty(JavaAccess<?> access) {
        return READERS.stream().anyMatch(reader ->
                access.getTargetOwner().getName().equals(reader.get(0)) && access.getName().equals(reader.get(1)));
    }

    /**
     * 呼び出す場所のメソッドの名前を返す。
     *
     * @param access 呼び出しかメソッド参照
     * @return 場所の名前。ラムダの中は lambda
     */
    private static String originName(JavaAccess<?> access) {
        String name = access.getOrigin().getName();
        return name.startsWith("lambda$") ? "lambda" : name;
    }

    /**
     * パッケージを除いた、入れ子のクラスの名前（外側のクラスの名前を含む）を返す。
     *
     * @param javaClass クラス
     * @return パッケージを除いた名前
     */
    private static String simpleName(JavaClass javaClass) {
        return javaClass.getName().substring(javaClass.getName().lastIndexOf('.') + 1);
    }
}
