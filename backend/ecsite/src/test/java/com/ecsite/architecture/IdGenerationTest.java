package com.ecsite.architecture;

import com.ecsite.architecture.sample.idgeneration.AllowedRandomExamples;
import com.ecsite.architecture.sample.idgeneration.CallsRandomUuid;
import com.ecsite.architecture.sample.idgeneration.CallsRandomUuidReference;
import com.ecsite.architecture.sample.idgeneration.CreatesRandom;
import com.ecsite.architecture.sample.idgeneration.CreatesRandomReference;
import com.ecsite.architecture.sample.idgeneration.CreatesRandomWithSeed;
import com.ecsite.architecture.sample.idgeneration.CreatesSecureRandom;
import com.ecsite.architecture.sample.idgeneration.CreatesSecureRandomReference;
import com.ecsite.architecture.sample.idgeneration.CreatesSecureRandomWithSeed;
import com.ecsite.architecture.sample.idgeneration.ExampleEventIdMethod;
import com.ecsite.architecture.sample.idgeneration.ExampleEventIdWithOtherMethod;
import com.ecsite.architecture.sample.idgeneration.ExampleIdGenerator;
import com.ecsite.architecture.sample.idgeneration.ExampleRandomConfig;
import com.ecsite.architecture.sample.idgeneration.InjectsIdGeneration;
import com.ecsite.architecture.sample.idgeneration.RandomConstructorExamples;
import com.ecsite.architecture.sample.idgeneration.RandomMethodExamples;
import com.ecsite.architecture.sample.idgeneration.RandomValueExamples;
import com.ecsite.support.ProductionClasses;
import com.tngtech.archunit.core.domain.AccessTarget.CodeUnitAccessTarget;
import com.tngtech.archunit.core.domain.JavaAccess;
import com.tngtech.archunit.core.domain.JavaClass;
import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.domain.JavaConstructor;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.lang.ArchCondition;
import com.tngtech.archunit.lang.ArchRule;
import com.tngtech.archunit.lang.ConditionEvents;
import com.tngtech.archunit.lang.SimpleConditionEvent;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Named;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

import java.security.SecureRandom;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Predicate;
import java.util.random.RandomGenerator;
import java.util.stream.Stream;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;
import static org.assertj.core.api.Assertions.assertThat;

/**
 * 識別子と乱数の作り方の検査
 *
 * <p>根拠はバックエンドの書き方の「識別子と乱数は注入する」。次の 2 つを確認する。
 * <ul>
 *   <li>{@code UUID.randomUUID()} を呼ぶ（メソッド参照を含む）のは、識別子の生成の実装 {@code RandomIdGenerator} と、イベント ID を作る {@code DomainEvent.newEventId} だけ</li>
 *   <li>乱数の生成器を直接作る・得る（メソッド参照・コンストラクター参照を含む）のは、乱数の Bean を作る {@code RandomConfig} だけ。中のラムダは含め、内部クラスと匿名クラスは含めない</li>
 * </ul>
 */
class IdGenerationTest {

    // ============================== 定数 ==============================

    /**
     * 識別子の生成の実装
     */
    private static final String ID_GENERATOR = "com.ecsite.common.id.RandomIdGenerator";

    /**
     * イベント ID を作る静的メソッドを持つクラス
     */
    private static final String DOMAIN_EVENT = "com.ecsite.common.model.base.DomainEvent";

    /**
     * イベント ID を作る静的メソッドの名前
     */
    private static final String NEW_EVENT_ID = "newEventId";

    /**
     * 乱数の Bean の設定のクラス
     */
    private static final String RANDOM_CONFIG = "com.ecsite.config.RandomConfig";

    /**
     * 標準のライブラリを示す、パッケージ名の接頭辞
     */
    private static final String STANDARD_PACKAGE_PREFIX = "java.";

    /**
     * 乱数の値を得ることだけが目的の、標準の static メソッド
     *
     * <p>キーはメソッドを持つクラス、値はメソッドの名前。乱数の生成器から値を得る呼び出しの代わりに書かれるため、生成器を得る呼び出しと同じく禁じる。
     */
    private static final Map<Class<?>, String> RANDOM_VALUE_METHODS = Map.of(
            Math.class, "random",
            StrictMath.class, "random",
            SecureRandom.class, "getSeed");

    // ============================== テスト ==============================

    @Nested
    @DisplayName("本番のクラス")
    class ProductionCode {

        @Test
        @DisplayName("本番のクラスは、識別子の生成の実装とイベント ID の作成の外で、UUID.randomUUID() を呼ばない")
        void productionClassesDoNotCallRandomUuid() {
            // 操作と確認：本番の手書きのクラスに規則を当てる
            uuidRule(ID_GENERATOR, DOMAIN_EVENT, NEW_EVENT_ID).check(ProductionClasses.handwritten());
        }

        @Test
        @DisplayName("本番のクラスには、乱数の Bean の設定の外に、乱数の生成器を直接作る・得る呼び出しがない")
        void productionClassesDoNotCreateOrObtainRandomGenerator() {
            // 操作と確認：本番の手書きのクラスに規則を当てる
            randomRule(RANDOM_CONFIG).check(ProductionClasses.handwritten());
        }

        @Test
        @DisplayName("例外の一覧のクラスは、本番のクラスで UUID.randomUUID() を呼んでいる")
        void listedClassesCallRandomUuid() {
            // 準備：例外の一覧を空にした規則
            ArchRule withoutException = uuidRule("", "", "");

            // 操作：本番の手書きのクラスに規則を当てる
            List<String> details = withoutException.evaluate(ProductionClasses.handwritten()).getFailureReport().getDetails();

            // 確認：識別子の生成の実装とイベント ID を作るメソッドが違反になる（例外の一覧が使われている）
            assertThat(details).anyMatch(detail -> detail.contains(ID_GENERATOR));
            assertThat(details).anyMatch(detail -> detail.contains(DOMAIN_EVENT + "." + NEW_EVENT_ID));
        }

        @Test
        @DisplayName("例外の一覧のクラスは、本番のクラスで乱数の生成器を作っている")
        void listedClassCreatesRandomGenerator() {
            // 準備：例外の一覧を空にした規則
            ArchRule withoutException = randomRule("");

            // 操作：本番の手書きのクラスに規則を当てる
            List<String> details = withoutException.evaluate(ProductionClasses.handwritten()).getFailureReport().getDetails();

            // 確認：乱数の Bean の設定が違反になる（例外の一覧が使われている）
            assertThat(details).anyMatch(detail -> detail.contains(RANDOM_CONFIG));
        }
    }

    @Nested
    @DisplayName("識別子の規則")
    class UuidRule {

        @ParameterizedTest(name = "「{0}」")
        @MethodSource("com.ecsite.architecture.IdGenerationTest#uuidExamples")
        @DisplayName("規則は、UUID.randomUUID() を使う例に当たる")
        void ruleMatchesRandomUuid(Class<?> example) {
            // 準備：UUID.randomUUID() を使う例
            JavaClasses examples = new ClassFileImporter().importClasses(example);

            // 操作と確認：例外の一覧にないので違反になる
            assertThat(uuidRule(ID_GENERATOR, DOMAIN_EVENT, NEW_EVENT_ID).evaluate(examples).hasViolation()).isTrue();
        }

        @Test
        @DisplayName("規則は、例外の一覧のクラスには当たらない")
        void ruleDoesNotMatchListedClass() {
            // 準備：識別子の生成の実装に見立てた例（規則の対象を 0 件にしないため、規則に合う例も加える）
            JavaClasses examples = new ClassFileImporter().importClasses(ExampleIdGenerator.class, InjectsIdGeneration.class);

            // 操作と確認：例を例外の一覧に入れた規則では、違反にならない
            assertThat(uuidRule(ExampleIdGenerator.class.getName(), DOMAIN_EVENT, NEW_EVENT_ID).evaluate(examples).hasViolation()).isFalse();
        }

        @Test
        @DisplayName("規則は、例外のメソッドには当たらない")
        void ruleDoesNotMatchListedMethod() {
            // 準備：イベント ID を作る静的メソッドだけを持つ例（規則の対象を 0 件にしないため、規則に合う例も加える）
            JavaClasses examples = new ClassFileImporter().importClasses(ExampleEventIdMethod.class, InjectsIdGeneration.class);

            // 操作と確認：例を例外の一覧に入れた規則では、違反にならない
            assertThat(uuidRule(ID_GENERATOR, ExampleEventIdMethod.class.getName(), NEW_EVENT_ID).evaluate(examples).hasViolation()).isFalse();
        }

        @Test
        @DisplayName("規則は、例外のクラスの、例外のメソッドの外の呼び出しには当たる")
        void ruleMatchesOtherMethodOfListedClass() {
            // 準備：イベント ID を作る静的メソッドのほかに、別のメソッドも呼ぶ例
            JavaClasses examples = new ClassFileImporter().importClasses(ExampleEventIdWithOtherMethod.class);

            // 操作：クラスを例外の一覧に入れた規則を当てる
            ArchRule rule = uuidRule(ID_GENERATOR, ExampleEventIdWithOtherMethod.class.getName(), NEW_EVENT_ID);
            List<String> details = rule.evaluate(examples).getFailureReport().getDetails();

            // 確認：別のメソッドだけが違反になる
            assertThat(details).hasSize(1).allMatch(detail -> detail.contains("other()"));
        }

        @Test
        @DisplayName("規則は、注入した識別子の生成を使うクラスには当たらない")
        void ruleDoesNotMatchInjectedIds() {
            // 準備：注入して使う例
            JavaClasses examples = new ClassFileImporter().importClasses(InjectsIdGeneration.class);

            // 操作と確認：違反にならない
            assertThat(uuidRule(ID_GENERATOR, DOMAIN_EVENT, NEW_EVENT_ID).evaluate(examples).hasViolation()).isFalse();
        }
    }

    @Nested
    @DisplayName("乱数の規則")
    class RandomRule {

        @ParameterizedTest(name = "「{0}」")
        @MethodSource("com.ecsite.architecture.IdGenerationTest#randomConstructorExamples")
        @DisplayName("規則は、乱数の型のコンストラクターを呼ぶ例に当たる")
        void ruleMatchesRandomConstructor(Class<?> example) {
            // 準備：乱数の型のコンストラクターを呼ぶ例
            JavaClasses examples = new ClassFileImporter().importClasses(example);

            // 操作と確認：違反になる
            assertThat(randomRule(RANDOM_CONFIG).evaluate(examples).hasViolation()).isTrue();
        }

        @ParameterizedTest(name = "「{0}」")
        @MethodSource("com.ecsite.architecture.IdGenerationTest#randomMethodExamples")
        @DisplayName("規則は、戻り値が乱数の型である標準のメソッドを呼ぶ例に当たる")
        void ruleMatchesRandomMethod(Class<?> example) {
            // 準備：戻り値が乱数の型である標準のメソッドを呼ぶ例
            JavaClasses examples = new ClassFileImporter().importClasses(example);

            // 操作と確認：違反になる
            assertThat(randomRule(RANDOM_CONFIG).evaluate(examples).hasViolation()).isTrue();
        }

        @ParameterizedTest(name = "「{0}」")
        @MethodSource("com.ecsite.architecture.IdGenerationTest#randomValueExamples")
        @DisplayName("規則は、乱数の値を得るだけの標準の static メソッドを呼ぶ例に当たる")
        void ruleMatchesRandomValue(Class<?> example) {
            // 準備：乱数の値を得るだけの標準の static メソッドを呼ぶ例
            JavaClasses examples = new ClassFileImporter().importClasses(example);

            // 操作と確認：違反になる
            assertThat(randomRule(RANDOM_CONFIG).evaluate(examples).hasViolation()).isTrue();
        }

        @ParameterizedTest(name = "「{0}」")
        @MethodSource("com.ecsite.architecture.IdGenerationTest#allowedRandomExamples")
        @DisplayName("規則は、乱数の生成器を直接作る・得る呼び出しがない例には当たらない")
        void ruleDoesNotMatchAllowedRandom(Class<?> example) {
            // 準備：乱数の生成器を直接作る・得る呼び出しがない例
            JavaClasses examples = new ClassFileImporter().importClasses(example);

            // 操作と確認：違反にならない
            assertThat(randomRule(RANDOM_CONFIG).evaluate(examples).hasViolation()).isFalse();
        }

        @ParameterizedTest(name = "「{0}」")
        @MethodSource("com.ecsite.architecture.IdGenerationTest#listedClassInnerExamples")
        @DisplayName("規則は、例外の一覧のクラスの内部クラスには当たる")
        void ruleMatchesInnerClassOfListedClass(Class<?> example) {
            // 準備：乱数の Bean の設定に見立てた例の、内部クラスか匿名クラス（そのクラスだけを渡すので、見立てのクラスの中の呼び出しは確認しない）
            JavaClasses examples = new ClassFileImporter().importClasses(example);

            // 操作と確認：見立てのクラスを例外の一覧に入れた規則でも、違反になる
            assertThat(randomRule(ExampleRandomConfig.class.getName()).evaluate(examples).hasViolation()).isTrue();
        }

        @Test
        @DisplayName("規則は、例外の一覧のクラスには当たらない")
        void ruleDoesNotMatchListedClass() {
            // 準備：乱数の Bean の設定に見立てた例。クラスとその中のラムダで、乱数の生成器を作る（規則の対象を 0 件にしないため、規則に合う例も加える）
            JavaClasses examples = new ClassFileImporter().importClasses(ExampleRandomConfig.class, InjectsIdGeneration.class);

            // 操作と確認：例を例外の一覧に入れた規則では、違反にならない
            assertThat(randomRule(ExampleRandomConfig.class.getName()).evaluate(examples).hasViolation()).isFalse();
        }

        @Test
        @DisplayName("規則は、乱数を受け取るクラスには当たらない")
        void ruleDoesNotMatchInjectedRandom() {
            // 準備：注入して使う例
            JavaClasses examples = new ClassFileImporter().importClasses(InjectsIdGeneration.class);

            // 操作と確認：違反にならない
            assertThat(randomRule(RANDOM_CONFIG).evaluate(examples).hasViolation()).isFalse();
        }
    }

    // ============================== 準備の補助 ==============================

    /**
     * UUID.randomUUID() を使う例を返す。
     *
     * @return 例のクラス（使い方の名前を付ける）
     */
    static Stream<Named<Class<?>>> uuidExamples() {
        return Stream.of(
                Named.of("UUID.randomUUID()", CallsRandomUuid.class),
                Named.of("UUID::randomUUID", CallsRandomUuidReference.class));
    }

    /**
     * 乱数の型のコンストラクターを呼ぶ例を返す。
     *
     * <p>検査に渡すのは、各例のクラスだけである。そのため、例ごとに確認する呼び出しは次のとおりである。
     * <ul>
     *   <li>アプリで定義した乱数の型を作る例（{@code new MyRandom()}・{@code new MyGen()}）：作る側の {@code new}</li>
     *   <li>{@code MyRandom} そのもの：コンストラクターの中の {@code super()}</li>
     *   <li>匿名のサブクラスの例：匿名のクラスを作る {@code new}（匿名のクラスの中の {@code super()} は確認しない）</li>
     *   <li>ラムダの中で作る例：ラムダの中の {@code new}（ラムダの本体は同じクラスのメソッドになる）</li>
     * </ul>
     *
     * @return 例のクラス（作り方の名前を付ける）
     */
    static Stream<Named<Class<?>>> randomConstructorExamples() {
        return Stream.of(
                Named.of("new SecureRandom()", CreatesSecureRandom.class),
                Named.of("new SecureRandom(byte[])", CreatesSecureRandomWithSeed.class),
                Named.of("SecureRandom::new", CreatesSecureRandomReference.class),
                Named.of("new Random()", CreatesRandom.class),
                Named.of("new Random(long)", CreatesRandomWithSeed.class),
                Named.of("Random::new", CreatesRandomReference.class),
                Named.of("new SplittableRandom()", RandomConstructorExamples.CreatesSplittableRandom.class),
                Named.of("new SplittableRandom(long)", RandomConstructorExamples.CreatesSplittableRandomWithSeed.class),
                Named.of("SplittableRandom::new", RandomConstructorExamples.CreatesSplittableRandomReference.class),
                Named.of("new MyRandom()（Random を継承）", RandomConstructorExamples.CreatesMyRandom.class),
                Named.of("new MyGen()（RandomGenerator を実装）", RandomConstructorExamples.CreatesMyGen.class),
                Named.of("MyRandom のコンストラクターの super()", RandomConstructorExamples.MyRandom.class),
                Named.of("匿名のサブクラス new Random() { ... }", RandomConstructorExamples.CreatesAnonymousRandom.class),
                Named.of("ラムダの中の new SecureRandom()", RandomConstructorExamples.CreatesSecureRandomInLambda.class));
    }

    /**
     * 戻り値が乱数の型である標準のメソッドを呼ぶ例を返す。
     *
     * @return 例のクラス（呼び方の名前を付ける）
     */
    static Stream<Named<Class<?>>> randomMethodExamples() {
        return Stream.of(
                Named.of("ThreadLocalRandom.current()", RandomMethodExamples.CallsThreadLocalRandomCurrent.class),
                Named.of("ThreadLocalRandom::current", RandomMethodExamples.CallsThreadLocalRandomCurrentReference.class),
                Named.of("SecureRandom.getInstance(\"SHA1PRNG\")", RandomMethodExamples.CallsSecureRandomGetInstance.class),
                Named.of("SecureRandom.getInstanceStrong()", RandomMethodExamples.CallsSecureRandomGetInstanceStrong.class),
                Named.of("SecureRandom.getInstance(\"DRBG\", \"SUN\")", RandomMethodExamples.CallsSecureRandomGetInstanceWithProvider.class),
                Named.of("SecureRandom.getInstance(\"DRBG\", DrbgParameters.instantiation(...))",
                        RandomMethodExamples.CallsSecureRandomGetInstanceWithParameters.class),
                Named.of("RandomGenerator.getDefault()", RandomMethodExamples.CallsRandomGeneratorGetDefault.class),
                Named.of("RandomGenerator.of(\"L64X128MixRandom\")", RandomMethodExamples.CallsRandomGeneratorOf.class),
                Named.of("RandomGenerator.SplittableGenerator.of(...)", RandomMethodExamples.CallsSplittableGeneratorOf.class),
                Named.of("RandomGenerator.JumpableGenerator.of(...)", RandomMethodExamples.CallsJumpableGeneratorOf.class),
                Named.of("RandomGeneratorFactory.of(\"L64X128MixRandom\").create()", RandomMethodExamples.CallsFactoryOfCreate.class),
                Named.of("RandomGeneratorFactory.getDefault().create()", RandomMethodExamples.CallsFactoryGetDefaultCreate.class),
                Named.of("factory.create(long)", RandomMethodExamples.CallsFactoryCreateWithSeed.class),
                Named.of("RandomGeneratorFactory::create", RandomMethodExamples.CallsFactoryCreateReference.class),
                Named.of("Random.from(generator)", RandomMethodExamples.CallsRandomFrom.class),
                Named.of("注入した SplittableRandom の split()", RandomMethodExamples.CallsSplit.class),
                Named.of("注入した JumpableGenerator の copy()", RandomMethodExamples.CallsJumpableCopy.class),
                Named.of("注入した JumpableGenerator の copyAndJump()", RandomMethodExamples.CallsJumpableCopyAndJump.class),
                Named.of("注入した LeapableGenerator の copyAndLeap()", RandomMethodExamples.CallsLeapableCopyAndLeap.class));
    }

    /**
     * 乱数の値を得るだけの標準の static メソッドを呼ぶ例を返す。
     *
     * @return 例のクラス（呼び方の名前を付ける）
     */
    static Stream<Named<Class<?>>> randomValueExamples() {
        return Stream.of(
                Named.of("Math.random()", RandomValueExamples.CallsMathRandom.class),
                Named.of("StrictMath.random()", RandomValueExamples.CallsStrictMathRandom.class),
                Named.of("Math::random", RandomValueExamples.CallsMathRandomReference.class),
                Named.of("StrictMath::random", RandomValueExamples.CallsStrictMathRandomReference.class),
                Named.of("SecureRandom.getSeed(int)", RandomValueExamples.CallsSecureRandomGetSeed.class));
    }

    /**
     * 乱数の Bean の設定に見立てた例の、内部クラスと匿名クラスを返す。
     *
     * @return 例のクラス（場所の名前を付ける）
     */
    static Stream<Named<Class<?>>> listedClassInnerExamples() {
        return Stream.of(
                Named.of("設定のクラスの内部クラスの中の new SecureRandom()", ExampleRandomConfig.Inner.class),
                Named.of("設定のクラスの匿名クラスの中の new SecureRandom()", ExampleRandomConfig.ANONYMOUS.getClass()));
    }

    /**
     * 乱数の生成器を直接作る・得る呼び出しがない例を返す。
     *
     * <p>アプリのクラスの getter を呼ぶ例は、呼ぶ側のクラスだけを検査に渡す（getter を持つクラスは渡さない）。
     *
     * @return 例のクラス（場合の名前を付ける）
     */
    static Stream<Named<Class<?>>> allowedRandomExamples() {
        return Stream.of(
                Named.of("注入した生成器の nextInt(bound)・nextLong()・ints()・nextBytes(byte[])", AllowedRandomExamples.GetsValuesFromInjectedGenerator.class),
                Named.of("注入した SecureRandom の generateSeed(int)・setSeed(long)・reseed()", AllowedRandomExamples.UsesInjectedSecureRandom.class),
                Named.of("乱数の型を引数・項目の型として受け取るだけ", AllowedRandomExamples.ReceivesGenerator.class),
                Named.of("RandomGenerator.class、instanceof、キャスト、new Random[3]", AllowedRandomExamples.RefersToRandomType.class),
                Named.of("RandomGeneratorFactory.of(...)・getDefault()・all()・name()", AllowedRandomExamples.InspectsFactory.class),
                Named.of("Collections.shuffle(list, random)・new BigInteger(bits, random)", AllowedRandomExamples.PassesInjectedGenerator.class),
                Named.of("Collections.shuffle(List)", AllowedRandomExamples.ShufflesWithSharedRandom.class),
                Named.of("KeyGenerator.getInstance(\"AES\").generateKey()", AllowedRandomExamples.GeneratesKey.class),
                Named.of("アプリのクラスの、注入した生成器を返す getter", AllowedRandomExamples.CallsAppGetter.class));
    }

    // ============================== 規則の補助 ==============================

    /**
     * 例外の一覧の外で、UUID.randomUUID() を呼ぶ（メソッド参照を含む）ことを禁じる規則を作る。
     *
     * @param generator   呼んでよい、識別子の生成の実装のクラスの名前
     * @param eventClass  呼んでよい静的メソッドを持つ、イベントのクラスの名前
     * @param eventMethod 呼んでよい、イベント ID を作る静的メソッドの名前
     * @return 規則
     */
    private static ArchRule uuidRule(String generator, String eventClass, String eventMethod) {
        Predicate<JavaAccess<?>> listed = access -> access.getOriginOwner().getName().equals(generator)
                || (access.getOriginOwner().getName().equals(eventClass) && access.getOrigin().getName().equals(eventMethod));
        return noClasses()
                .should(usesAccess("UUID.randomUUID() を呼ぶ", IdGenerationTest::isRandomUuid, listed))
                .because("識別子は注入した IdGenerator で作る（バックエンドの書き方の「識別子と乱数は注入する」）");
    }

    /**
     * 例外の一覧の外で、乱数の生成器を直接作る・得る（メソッド参照・コンストラクター参照を含む）ことを禁じる規則を作る。
     *
     * <p>例外の一覧は、呼び出しのあるクラスの名前が一致するときだけ当てる。中のラムダは同じクラスのメソッドになるので含まれ、内部クラスと匿名クラスは含まれない。
     *
     * @param randomConfig 乱数の生成器を直接作る・得る呼び出しを書いてよいクラスの名前
     * @return 規則
     */
    private static ArchRule randomRule(String randomConfig) {
        Predicate<JavaAccess<?>> listed = access -> access.getOriginOwner().getName().equals(randomConfig);
        return noClasses()
                .should(usesAccess("乱数の生成器を直接作る・得る", IdGenerationTest::isRandomGeneratorAccess, listed))
                .because("乱数は、注入した RandomGenerator から使い、乱数の生成器を直接作る・得る呼び出しを書かない（バックエンドの書き方の「識別子と乱数は注入する」）");
    }

    /**
     * 呼び出しとメソッド参照・コンストラクター参照の両方から、対象へのアクセスを見つける条件を作る。
     *
     * <p>メソッド参照は、ArchUnit では呼び出しと別に扱われるので、両方を見る。
     *
     * @param description 条件の説明
     * @param target      対象のアクセスか
     * @param listed      例外の一覧のアクセスか（対象から除く）
     * @return 例外の一覧の外に、対象のアクセスがあれば満たす条件
     */
    private static ArchCondition<JavaClass> usesAccess(String description, Predicate<JavaAccess<?>> target, Predicate<JavaAccess<?>> listed) {
        return new ArchCondition<>(description) {
            @Override
            public void check(JavaClass javaClass, ConditionEvents events) {
                Stream.of(javaClass.getMethodCallsFromSelf(), javaClass.getMethodReferencesFromSelf(),
                                javaClass.getConstructorCallsFromSelf(), javaClass.getConstructorReferencesFromSelf())
                        .flatMap(accesses -> accesses.stream().map(access -> (JavaAccess<?>) access))
                        .filter(target)
                        .filter(listed.negate())
                        .forEach(access -> events.add(SimpleConditionEvent.satisfied(access, access.getDescription())));
            }
        };
    }

    /**
     * UUID.randomUUID() へのアクセスかを返す。
     *
     * @param access 呼び出しかメソッド参照
     * @return 呼ぶ先が {@link UUID#randomUUID()} なら true
     */
    private static boolean isRandomUuid(JavaAccess<?> access) {
        return access.getTargetOwner().isEquivalentTo(UUID.class) && access.getName().equals("randomUUID");
    }

    /**
     * 乱数の生成器を直接作る・得るアクセスかを返す。
     *
     * @param access 呼び出しか、メソッド参照・コンストラクター参照
     * @return 乱数の生成器を直接作る・得るアクセスなら true
     */
    private static boolean isRandomGeneratorAccess(JavaAccess<?> access) {
        return isRandomConstructor(access) || isRandomFactoryMethod(access) || isRandomValueMethod(access);
    }

    /**
     * 乱数の型のコンストラクターへのアクセスかを返す。
     *
     * <p>乱数の型は、{@link RandomGenerator} に代入できる型で、アプリで定義した型と匿名のサブクラスを含む。
     *
     * @param access 呼び出しかコンストラクター参照
     * @return 呼ぶ先が乱数の型のコンストラクターなら true
     */
    private static boolean isRandomConstructor(JavaAccess<?> access) {
        return access.getName().equals(JavaConstructor.CONSTRUCTOR_NAME) && access.getTargetOwner().isAssignableTo(RandomGenerator.class);
    }

    /**
     * 戻り値が乱数の型である、標準のライブラリのメソッドへのアクセスかを返す。
     *
     * <p>戻り値の型は、宣言の型の型消去後の型で判定する。例えば、{@code RandomGeneratorFactory.create()} の戻り値の型消去後の型は、{@link RandomGenerator} になる。
     *
     * @param access 呼び出しかメソッド参照
     * @return 呼ぶ先が標準のライブラリのメソッドで、戻り値の型が {@link RandomGenerator} に代入できるなら true
     */
    private static boolean isRandomFactoryMethod(JavaAccess<?> access) {
        return access.getTarget() instanceof CodeUnitAccessTarget target
                && isStandardLibrary(access.getTargetOwner())
                && target.getRawReturnType().isAssignableTo(RandomGenerator.class);
    }

    /**
     * 標準のライブラリのクラスかを返す。
     *
     * <p>パッケージの名前が {@value #STANDARD_PACKAGE_PREFIX} で始まるかで判定する。Java の実行環境は、このパッケージにクラスを定義することを標準のライブラリにだけ許し、
     * アプリと他のライブラリには許さないため。{@code javax.} は、他のライブラリも使うので含めない。
     *
     * @param owner 呼ぶ先のメソッドを持つクラス
     * @return 標準のライブラリのクラスなら true
     */
    private static boolean isStandardLibrary(JavaClass owner) {
        return owner.getPackageName().startsWith(STANDARD_PACKAGE_PREFIX);
    }

    /**
     * 乱数の値を得ることだけが目的の、標準の static メソッドへのアクセスかを返す。
     *
     * @param access 呼び出しかメソッド参照
     * @return 呼ぶ先が {@link #RANDOM_VALUE_METHODS} のメソッドなら true
     */
    private static boolean isRandomValueMethod(JavaAccess<?> access) {
        return RANDOM_VALUE_METHODS.entrySet().stream()
                .anyMatch(method -> access.getTargetOwner().isEquivalentTo(method.getKey()) && access.getName().equals(method.getValue()));
    }
}
