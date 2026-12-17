package com.ecsite.architecture;

import com.ecsite.architecture.sample.eventpublishing.module.sample.application.ServiceCallsPublishEvent;
import com.ecsite.architecture.sample.eventpublishing.module.sample.application.ServicePassesMethodReference;
import com.ecsite.architecture.sample.eventpublishing.module.sample.infrastructure.mock.CallsPublishEventOutsidePersistence;
import com.ecsite.architecture.sample.eventpublishing.module.sample.infrastructure.persistence.CallsContextPublishEvent;
import com.ecsite.architecture.sample.eventpublishing.module.sample.infrastructure.persistence.CallsPublishApplicationEvent;
import com.ecsite.architecture.sample.eventpublishing.module.sample.infrastructure.persistence.CallsPublishEvent;
import com.ecsite.architecture.sample.eventpublishing.module.sample.infrastructure.persistence.PassesMethodReference;
import com.ecsite.architecture.sample.eventpublishing.module.sample.infrastructure.persistence.PassesPublisherToDomainEvents;
import com.ecsite.common.model.base.DomainEvents;
import com.ecsite.support.ProductionClasses;
import com.tngtech.archunit.base.DescribedPredicate;
import com.tngtech.archunit.core.domain.JavaAccess;
import com.tngtech.archunit.core.domain.JavaClass;
import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.lang.ArchCondition;
import com.tngtech.archunit.lang.ArchRule;
import com.tngtech.archunit.lang.ConditionEvents;
import com.tngtech.archunit.lang.SimpleConditionEvent;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.context.ApplicationContext;
import org.springframework.context.ApplicationEventPublisher;

import java.util.List;
import java.util.stream.Stream;

import static com.ecsite.architecture.ArchRuleViolations.assertNoViolation;
import static com.ecsite.architecture.ArchRuleViolations.assertViolation;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.classes;
import static org.assertj.core.api.Assertions.assertThat;

/**
 * イベントの送り出しの検査
 *
 * <p>根拠はバックエンドのアーキテクチャの「モジュール間の連携」。
 * モジュールの infrastructure は、イベントを {@code DomainEvents} を通して送り出し、
 * {@code ApplicationEventPublisher} の {@code publishEvent} を直接呼ばない。
 * {@code ApplicationContext} など、{@code ApplicationEventPublisher} を継承した型を通した呼び出しと、
 * メソッド参照、引数の型の違う {@code publishEvent} も対象。
 * レベル B の application の service は、直接呼んでよい。
 */
class EventPublishingTest {

    // ============================== 定数 ==============================

    /**
     * 例のモジュールのパッケージ
     */
    private static final String EXAMPLE_MODULE_PACKAGE = "com.ecsite.architecture.sample.eventpublishing.module";

    /**
     * イベントを送り出すメソッドの名前
     */
    private static final String PUBLISH_EVENT = "publishEvent";

    // ============================== テスト ==============================

    @Nested
    @DisplayName("本番のクラス")
    class ProductionCode {

        @Test
        @DisplayName("infrastructure のクラスは、publishEvent を直接呼ばない（DomainEvents を通す）")
        void infrastructureDoesNotCallPublishEvent() {
            // 準備：本番のクラスに、infrastructure のクラスと、DomainEvents を使う infrastructure のクラスが 1 件以上ある
            JavaClasses classes = ProductionClasses.modules();
            List<JavaClass> infrastructure = classes.stream().filter(EventPublishingTest::isInfrastructure).toList();
            ProductionClasses.requireNotEmpty(infrastructure, "infrastructure のクラス");
            ProductionClasses.requireNotEmpty(infrastructure.stream().filter(EventPublishingTest::usesDomainEvents).toList(),
                    "DomainEvents を使う infrastructure のクラス");

            // 操作と確認：本番のモジュールのクラスに規則を当てる
            rule(ProductionClasses.MODULE_PACKAGE).check(classes);
        }
    }

    @Nested
    @DisplayName("規則")
    class Rule {

        @Test
        @DisplayName("規則は、infrastructure のクラスが呼ぶ publishEvent に当たる")
        void ruleMatchesPublishEvent() {
            assertViolation(exampleDetails(), CallsPublishEvent.class, ApplicationEventPublisher.class);
        }

        @Test
        @DisplayName("規則は、publishEvent をメソッド参照で渡す infrastructure のクラスに当たる")
        void ruleMatchesMethodReference() {
            assertViolation(exampleDetails(), PassesMethodReference.class, ApplicationEventPublisher.class);
        }

        @Test
        @DisplayName("規則は、ApplicationContext の publishEvent に当たる")
        void ruleMatchesApplicationContext() {
            assertViolation(exampleDetails(), CallsContextPublishEvent.class, ApplicationContext.class);
        }

        @Test
        @DisplayName("規則は、ApplicationEvent を引数に取る publishEvent に当たる")
        void ruleMatchesApplicationEventOverload() {
            assertViolation(exampleDetails(), CallsPublishApplicationEvent.class, ApplicationEventPublisher.class);
        }

        @Test
        @DisplayName("規則は、persistence でない infrastructure のパッケージの publishEvent に当たる")
        void ruleMatchesOutsidePersistence() {
            assertViolation(exampleDetails(), CallsPublishEventOutsidePersistence.class, ApplicationEventPublisher.class);
        }

        @Test
        @DisplayName("規則は、publishEvent を呼ぶ例だけに当たる")
        void ruleMatchesOnlyPublishingExamples() {
            assertThat(exampleDetails()).hasSize(5);
        }

        @Test
        @DisplayName("規則は、ApplicationEventPublisher を DomainEvents に渡すだけの infrastructure のクラスには当たらない")
        void ruleDoesNotMatchPassingToDomainEvents() {
            assertNoViolation(exampleDetails(), PassesPublisherToDomainEvents.class);
        }

        @Test
        @DisplayName("規則は、DomainEvents 自身が呼ぶ publishEvent には当たらない")
        void ruleDoesNotMatchDomainEvents() {
            // 準備：DomainEvents 自身（publishEvent をメソッド参照で渡す）
            JavaClasses domainEvents = new ClassFileImporter().importClasses(DomainEvents.class);

            // 操作と確認：違反にならない
            assertThat(rule(ProductionClasses.MODULE_PACKAGE).evaluate(domainEvents).hasViolation()).isFalse();
        }

        @Test
        @DisplayName("規則は、application の service が呼ぶ publishEvent には当たらない（メソッド参照を含む）")
        void ruleDoesNotMatchApplicationService() {
            assertNoViolation(exampleDetails(), ServiceCallsPublishEvent.class);
            assertNoViolation(exampleDetails(), ServicePassesMethodReference.class);
        }
    }

    // ============================== 確認の補助 ==============================

    /**
     * 例に規則を当てたときの、違反の詳細を返す。
     *
     * @return 違反の詳細
     */
    private static List<String> exampleDetails() {
        JavaClasses examples = new ClassFileImporter().importClasses(
                ServiceCallsPublishEvent.class, ServicePassesMethodReference.class, CallsPublishEventOutsidePersistence.class,
                CallsContextPublishEvent.class, CallsPublishApplicationEvent.class, CallsPublishEvent.class,
                PassesMethodReference.class, PassesPublisherToDomainEvents.class);
        return rule(EXAMPLE_MODULE_PACKAGE).evaluate(examples).getFailureReport().getDetails();
    }

    // ============================== 規則の補助 ==============================

    /**
     * モジュールの infrastructure のクラスが、publishEvent を直接呼ばない規則を返す。
     *
     * @param modulePackage モジュールのパッケージ（モジュールの名前を除く）
     * @return 規則
     */
    private static ArchRule rule(String modulePackage) {
        return classes()
                .that(DescribedPredicate.describe("are in infrastructure of a module",
                        javaClass -> isInfrastructure(javaClass, modulePackage)))
                .should(new NotCallPublishEventCondition())
                .allowEmptyShould(true);
    }

    /**
     * クラスが、本番のモジュールの infrastructure にあるかを返す。
     *
     * @param javaClass クラス
     * @return あれば true
     */
    private static boolean isInfrastructure(JavaClass javaClass) {
        return isInfrastructure(javaClass, ProductionClasses.MODULE_PACKAGE);
    }

    /**
     * クラスが、モジュールの infrastructure（その下のパッケージを含む）にあるかを返す。
     *
     * @param javaClass     クラス
     * @param modulePackage モジュールのパッケージ（モジュールの名前を除く）
     * @return あれば true
     */
    private static boolean isInfrastructure(JavaClass javaClass, String modulePackage) {
        return JavaClass.Predicates.resideInAPackage(modulePackage + ".*.infrastructure..").test(javaClass);
    }

    /**
     * クラスが {@code DomainEvents} を使うかを返す。
     *
     * @param javaClass クラス
     * @return 使うなら true
     */
    private static boolean usesDomainEvents(JavaClass javaClass) {
        return javaClass.getDirectDependenciesFromSelf().stream()
                .anyMatch(dependency -> dependency.getTargetClass().isEquivalentTo(DomainEvents.class));
    }

    /**
     * クラスが、{@code publishEvent} を呼ばないという条件
     *
     * <p>対象は、{@code ApplicationEventPublisher} かそれを継承・実装した型の {@code publishEvent} の呼び出しと、メソッド参照。
     */
    private static final class NotCallPublishEventCondition extends ArchCondition<JavaClass> {

        /**
         * 条件を作る。
         */
        NotCallPublishEventCondition() {
            super("not call publishEvent of ApplicationEventPublisher");
        }

        /**
         * クラスの publishEvent の呼び出しとメソッド参照を、違反として記録する。
         *
         * @param javaClass クラス
         * @param events    違反の記録
         */
        @Override
        public void check(JavaClass javaClass, ConditionEvents events) {
            Stream<JavaAccess<?>> accesses = Stream.concat(
                    javaClass.getMethodCallsFromSelf().stream(), javaClass.getMethodReferencesFromSelf().stream());
            accesses.filter(access -> access.getTarget().getName().equals(PUBLISH_EVENT)
                            && access.getTargetOwner().isAssignableTo(ApplicationEventPublisher.class))
                    .forEach(access -> events.add(SimpleConditionEvent.violated(access, access.getDescription())));
        }
    }
}
