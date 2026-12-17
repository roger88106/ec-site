package com.ecsite.architecture;

import com.ecsite.architecture.sample.constraintviolation.CatchesSuperType;
import com.ecsite.architecture.sample.constraintviolation.CatchesWithVariable;
import com.ecsite.architecture.sample.constraintviolation.CatchesWithoutVariable;
import com.ecsite.architecture.sample.constraintviolation.CatchesYamlDuplicateKey;
import com.ecsite.architecture.sample.constraintviolation.ChecksInstanceof;
import com.ecsite.architecture.sample.constraintviolation.UsesAsSignature;
import com.ecsite.architecture.sample.constraintviolation.UsesDbConflict;
import com.ecsite.architecture.sample.constraintviolation.UsesInAnnotationValue;
import com.ecsite.architecture.sample.constraintviolation.UsesInThrows;
import com.ecsite.architecture.sample.constraintviolation.UsesTranslator;
import com.ecsite.architecture.sample.constraintviolation.common.persistence.ExampleDbConflict;
import com.ecsite.architecture.sample.constraintviolation.common.persistence.ExampleTranslator;
import com.ecsite.support.ProductionClasses;
import com.tngtech.archunit.base.DescribedPredicate;
import com.tngtech.archunit.core.domain.Dependency;
import com.tngtech.archunit.core.domain.JavaClass;
import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.lang.ArchCondition;
import com.tngtech.archunit.lang.ArchRule;
import com.tngtech.archunit.lang.ConditionEvents;
import com.tngtech.archunit.lang.SimpleConditionEvent;
import org.jooq.exception.IntegrityConstraintViolationException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Named;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.postgresql.util.PSQLException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.DuplicateKeyException;

import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import static com.ecsite.architecture.ArchRuleViolations.assertViolation;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.classes;
import static org.assertj.core.api.Assertions.assertThat;

/**
 * DB の制約違反の例外の検査
 *
 * <p>根拠はバックエンドの書き方の「DB の制約の違反は業務のエラーに変えるか、重複を吸収する」。
 * DB の制約違反の例外の型は、{@code common.persistence}（その下を含む）だけが使う。
 * 他のクラスは、変換のクラスが返すドメインの例外を使う。
 * 型は完全修飾名で決めるので、別のライブラリーにある同じ単純名の例外は対象でない。
 *
 * <p>使い方は、catch、引数と戻り値、throws、アノテーションの値、instanceof など、クラスがその型に依存する形の全て。
 * 上位の例外（{@code DataAccessException}）を受けて、SQLState の値で見分ける形と、switch で型ごとに場合分けする形は、検出しない。
 */
class ConstraintViolationExceptionTest {

    // ============================== 定数 ==============================

    /**
     * 制約違反の例外を使ってよいパッケージ
     */
    private static final String PERSISTENCE_PACKAGE = "com.ecsite.common.persistence";

    /**
     * 例の、制約違反の例外を使ってよいパッケージ
     */
    private static final String EXAMPLE_PERSISTENCE_PACKAGE = "com.ecsite.architecture.sample.constraintviolation.common.persistence";

    /**
     * 例のパッケージ
     */
    private static final String EXAMPLE_PACKAGE = "com.ecsite.architecture.sample.constraintviolation";

    /**
     * 制約違反の例外の型（完全修飾名）
     */
    private static final Set<String> CONSTRAINT_VIOLATION_EXCEPTIONS = Set.of(
            "org.postgresql.util.PSQLException",
            "org.springframework.dao.DataIntegrityViolationException",
            "org.springframework.dao.DuplicateKeyException",
            "org.jooq.exception.IntegrityConstraintViolationException");

    // ============================== テスト ==============================

    @Nested
    @DisplayName("本番のクラス")
    class ProductionCode {

        @Test
        @DisplayName("common.persistence の外のクラスは、制約違反の例外の型を使わない")
        void classesOutsidePersistenceDoNotUseConstraintViolationExceptions() {
            // 準備：規則の対象が 0 件にならない（本番のクラスに、common.persistence の外のクラスがある）
            JavaClasses classes = ProductionClasses.all();
            ProductionClasses.requireNotEmpty(classes.stream().filter(javaClass -> !isInPersistence(javaClass, PERSISTENCE_PACKAGE)).toList(),
                    "common.persistence の外のクラス");

            // 操作と確認：本番のクラスに規則を当てる
            rule(PERSISTENCE_PACKAGE).check(classes);
        }

        @Test
        @DisplayName("common.persistence は、制約違反の例外の型を使っている（使われなくなった規則に気づく）")
        void persistenceUsesConstraintViolationExceptions() {
            // 操作：common.persistence のクラスのうち、制約違反の例外を使うもの
            List<JavaClass> users = ProductionClasses.all().stream()
                    .filter(javaClass -> isInPersistence(javaClass, PERSISTENCE_PACKAGE))
                    .filter(javaClass -> !usedConstraintViolationExceptions(javaClass).isEmpty())
                    .toList();

            // 確認：1 件以上ある
            ProductionClasses.requireNotEmpty(users, "制約違反の例外を使う common.persistence のクラス");
        }
    }

    @Nested
    @DisplayName("規則")
    class Rule {

        @ParameterizedTest(name = "「{0}」")
        @MethodSource("com.ecsite.architecture.ConstraintViolationExceptionTest#forbiddenExamples")
        @DisplayName("規則は、制約違反の例外の型を使う例に当たる")
        void ruleMatchesUse(Class<?> example, Class<?> type) {
            // 準備：制約違反の例外を使う例
            JavaClasses examples = new ClassFileImporter().importClasses(example);

            // 操作：規則を当てる
            List<String> details = rule(EXAMPLE_PERSISTENCE_PACKAGE).evaluate(examples).getFailureReport().getDetails();

            // 確認：使った型への違反が 1 件ある
            assertViolation(details, example, type);
        }

        @Test
        @DisplayName("規則は、common.persistence の例には当たらない")
        void ruleDoesNotMatchPersistence() {
            // 準備：common.persistence の例
            JavaClasses examples = new ClassFileImporter().importClasses(ExampleTranslator.class, ExampleDbConflict.class);

            // 操作と確認：違反にならない
            assertThat(rule(EXAMPLE_PERSISTENCE_PACKAGE).evaluate(examples).hasViolation()).isFalse();
        }

        @Test
        @DisplayName("規則は、common.persistence の外に置いた同じ例には当たる（例外のパッケージが使われている）")
        void ruleMatchesPersistenceExampleOutsidePersistence() {
            // 準備：common.persistence の例
            JavaClasses examples = new ClassFileImporter().importClasses(ExampleTranslator.class);

            // 操作と確認：例外のパッケージを別の名前にすると違反になる
            assertThat(rule(EXAMPLE_PACKAGE + ".other").evaluate(examples).hasViolation()).isTrue();
        }

        @Test
        @DisplayName("規則は、同じ単純名の別のライブラリーの例外と、上位の DataAccessException には当たらない")
        void ruleDoesNotMatchOtherTypes() {
            // 準備：同じ単純名の別のライブラリーの例外と、上位の例外を catch で受ける例
            JavaClasses examples = new ClassFileImporter().importClasses(CatchesYamlDuplicateKey.class, CatchesSuperType.class);

            // 操作と確認：違反にならない
            assertThat(rule(EXAMPLE_PERSISTENCE_PACKAGE).evaluate(examples).hasViolation()).isFalse();
        }

        @Test
        @DisplayName("規則は、変換のクラスと競合の判定のクラスを使う側には当たらない")
        void ruleDoesNotMatchUsersOfTranslator() {
            // 準備：変換のクラスを使う Repository と、競合の判定のクラスを使うハンドラーの例
            JavaClasses examples = new ClassFileImporter().importClasses(UsesTranslator.class, UsesDbConflict.class);

            // 操作と確認：違反にならない
            assertThat(rule(EXAMPLE_PERSISTENCE_PACKAGE).evaluate(examples).hasViolation()).isFalse();
        }
    }

    // ============================== 準備の補助 ==============================

    /**
     * 規則に当たる例（制約違反の例外を使う）と、使った型を返す。
     *
     * @return 例のクラス（使い方の名前を付ける）と、使った制約違反の例外の型
     */
    static Stream<Arguments> forbiddenExamples() {
        return Stream.of(
                Arguments.of(Named.of("変数を使わない catch", CatchesWithoutVariable.class), PSQLException.class),
                Arguments.of(Named.of("変数を使う catch", CatchesWithVariable.class), DataIntegrityViolationException.class),
                Arguments.of(Named.of("引数の型", UsesAsSignature.class), IntegrityConstraintViolationException.class),
                Arguments.of(Named.of("戻り値の型", UsesAsSignature.class), DuplicateKeyException.class),
                Arguments.of(Named.of("throws", UsesInThrows.class), DuplicateKeyException.class),
                Arguments.of(Named.of("アノテーションの値だけ", UsesInAnnotationValue.class), DataIntegrityViolationException.class),
                Arguments.of(Named.of("上位の例外を受けた instanceof", ChecksInstanceof.class), DuplicateKeyException.class));
    }

    // ============================== 規則の補助 ==============================

    /**
     * common.persistence の外のクラスが、制約違反の例外の型を使わない規則を返す。
     *
     * @param persistencePackage 制約違反の例外を使ってよいパッケージ（その下を含む）
     * @return 規則
     */
    private static ArchRule rule(String persistencePackage) {
        return classes()
                .that(DescribedPredicate.describe("are outside " + persistencePackage,
                        javaClass -> !isInPersistence(javaClass, persistencePackage)))
                .should(new NotUseConstraintViolationExceptionCondition())
                .allowEmptyShould(true);
    }

    /**
     * クラスが、指定したパッケージ（その下を含む）にあるかを返す。
     *
     * @param javaClass          クラス
     * @param persistencePackage パッケージ
     * @return あれば true
     */
    private static boolean isInPersistence(JavaClass javaClass, String persistencePackage) {
        return ProductionClasses.isInPackage(javaClass.getPackageName(), persistencePackage);
    }

    /**
     * クラスが使う、制約違反の例外の型を返す。
     *
     * <p>クラスの依存（項目、引数、戻り値、throws、アノテーションの値、instanceof など）に加えて、catch で受ける型を見る。
     * catch の型は ArchUnit の直接の依存に入らないので、メソッドの try-catch の情報から読む。
     *
     * @param javaClass クラス
     * @return 使う制約違反の例外の型の完全修飾名（名前の順）
     */
    private static Set<String> usedConstraintViolationExceptions(JavaClass javaClass) {
        Stream<JavaClass> dependencies = javaClass.getDirectDependenciesFromSelf().stream().map(Dependency::getTargetClass);
        Stream<JavaClass> caught = javaClass.getCodeUnits().stream()
                .flatMap(codeUnit -> codeUnit.getTryCatchBlocks().stream())
                .flatMap(block -> block.getCaughtThrowables().stream());
        return Stream.concat(dependencies, caught)
                .map(JavaClass::getName)
                .filter(CONSTRAINT_VIOLATION_EXCEPTIONS::contains)
                .collect(Collectors.toCollection(TreeSet::new));
    }

    /**
     * クラスが、制約違反の例外の型を使わないという条件
     *
     * <p>型ごとに違反を 1 件記録する。
     */
    private static final class NotUseConstraintViolationExceptionCondition extends ArchCondition<JavaClass> {

        /**
         * 条件を作る。
         */
        NotUseConstraintViolationExceptionCondition() {
            super("not use the constraint violation exception types");
        }

        /**
         * クラスが使う制約違反の例外の型を、違反として記録する。
         *
         * @param javaClass クラス
         * @param events    違反の記録
         */
        @Override
        public void check(JavaClass javaClass, ConditionEvents events) {
            for (String type : usedConstraintViolationExceptions(javaClass)) {
                events.add(SimpleConditionEvent.violated(javaClass, "%s は制約違反の例外 %s を使う".formatted(javaClass.getName(), type)));
            }
        }
    }
}
