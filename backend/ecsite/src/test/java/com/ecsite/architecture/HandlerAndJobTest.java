package com.ecsite.architecture;

import com.ecsite.architecture.sample.handlerjob.dependency.module.sample.application.AllowedHandler;
import com.ecsite.architecture.sample.handlerjob.dependency.module.sample.application.AllowedJob;
import com.ecsite.architecture.sample.handlerjob.dependency.module.sample.application.BaseClassAggregateHandler;
import com.ecsite.architecture.sample.handlerjob.dependency.module.sample.application.BaseHandler;
import com.ecsite.architecture.sample.handlerjob.dependency.module.sample.application.CustomListener;
import com.ecsite.architecture.sample.handlerjob.dependency.module.sample.application.CustomListenerHandler;
import com.ecsite.architecture.sample.handlerjob.dependency.module.sample.application.DefaultMethodListener;
import com.ecsite.architecture.sample.handlerjob.dependency.module.sample.application.DefaultMethodListenerHandler;
import com.ecsite.architecture.sample.handlerjob.dependency.module.sample.application.DomainPortJob;
import com.ecsite.architecture.sample.handlerjob.dependency.module.sample.application.EntityHandler;
import com.ecsite.architecture.sample.handlerjob.dependency.module.sample.application.InheritedHandler;
import com.ecsite.architecture.sample.handlerjob.dependency.module.sample.application.JobCallsAggregateJob;
import com.ecsite.architecture.sample.handlerjob.dependency.module.sample.application.ListenerWithPortHandler;
import com.ecsite.architecture.sample.handlerjob.dependency.module.sample.application.NestedAggregateHandler;
import com.ecsite.architecture.sample.handlerjob.dependency.module.sample.application.NestedClassHandler;
import com.ecsite.architecture.sample.handlerjob.dependency.module.sample.application.RepeatedScheduleJob;
import com.ecsite.architecture.sample.handlerjob.dependency.module.sample.application.SampleService;
import com.ecsite.architecture.sample.handlerjob.dependency.module.sample.application.model.SampleView;
import com.ecsite.architecture.sample.handlerjob.dependency.module.sample.application.port.SampleRepository;
import com.ecsite.architecture.sample.handlerjob.dependency.module.sample.domain.SampleAggregate;
import com.ecsite.architecture.sample.handlerjob.dependency.module.sample.domain.SampleBaseAggregate;
import com.ecsite.architecture.sample.handlerjob.dependency.module.sample.domain.SampleCreatedEvent;
import com.ecsite.architecture.sample.handlerjob.dependency.module.sample.domain.SampleEntity;
import com.ecsite.architecture.sample.handlerjob.dependency.module.sample.domain.SampleId;
import com.ecsite.architecture.sample.handlerjob.dependency.module.sample.domain.tax.port.TaxDirectory;
import com.ecsite.architecture.sample.handlerjob.naming.BothHandler;
import com.ecsite.architecture.sample.handlerjob.naming.BothJob;
import com.ecsite.architecture.sample.handlerjob.naming.MarkedListener;
import com.ecsite.architecture.sample.handlerjob.naming.OrderListener;
import com.ecsite.architecture.sample.handlerjob.naming.OutcomeHandler;
import com.ecsite.architecture.sample.handlerjob.naming.PlainHandler;
import com.ecsite.architecture.sample.handlerjob.naming.ProperHandler;
import com.ecsite.architecture.sample.handlerjob.naming.ProperJob;
import com.ecsite.architecture.sample.handlerjob.naming.ReportScheduler;
import com.ecsite.common.model.base.AggregateRoot;
import com.ecsite.support.ProductionClasses;
import com.tngtech.archunit.base.DescribedPredicate;
import com.tngtech.archunit.core.domain.JavaClass;
import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.domain.JavaMethod;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.lang.ArchRule;
import org.jmolecules.ddd.annotation.Entity;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.scheduling.annotation.Schedules;

import java.util.List;
import java.util.function.Predicate;

import static com.ecsite.architecture.ArchRuleViolations.assertNoViolation;
import static com.ecsite.architecture.ArchRuleViolations.assertViolation;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;
import static org.assertj.core.api.Assertions.assertThat;

/**
 * ハンドラーとジョブの依存と名前の検査
 *
 * <p>根拠はバックエンドの書き方の「名前の形」。
 * ハンドラーとジョブは、メソッドのアノテーションで決める。クラスの名前では決めない（名前を検査するので、名前で決めると検査が空になる）。
 * 依存と名前は、対象の決め方を共有するので、1 つのファイルに置く。
 *
 * <p>対象は、{@code @EventListener}（それをメタアノテーションに持つものを含む）か {@code @Scheduled} を付けたメソッドを持つクラス。
 * 親のクラスやインターフェースから継承したメソッドも見る。
 */
class HandlerAndJobTest {

    // ============================== 定数 ==============================

    /**
     * 依存の違反の例の、モジュールのパッケージ
     */
    private static final String EXAMPLE_MODULE_PACKAGE = "com.ecsite.architecture.sample.handlerjob.dependency.module";

    /**
     * リスナーのクラスの名前の終わり
     */
    private static final String HANDLER_SUFFIX = "Handler";

    /**
     * ジョブのクラスの名前の終わり
     */
    private static final String JOB_SUFFIX = "Job";

    // ============================== テスト ==============================

    @Nested
    @DisplayName("依存")
    class Dependencies {

        @Test
        @DisplayName("モジュールのハンドラーとジョブは、port、集約、entity に依存しない（service に委ねる）")
        void handlersAndJobsDoNotDependOnPortsOrAggregates() {
            // 準備：本番のモジュールのクラスに、リスナーとジョブのそれぞれが 1 件以上ある
            JavaClasses classes = ProductionClasses.modules();
            ProductionClasses.requireNotEmpty(classesWith(classes, HandlerAndJobTest::isListenerMethod), "リスナーのメソッドを持つクラス");
            ProductionClasses.requireNotEmpty(classesWith(classes, HandlerAndJobTest::isScheduledMethod), "@Scheduled のメソッドを持つクラス");

            // 操作と確認：本番のモジュールのクラスに規則を当てる
            dependencyRule(ProductionClasses.MODULE_PACKAGE).check(classes);
        }

        @Test
        @DisplayName("規則は、リスナーのクラスの port の項目に当たる")
        void ruleMatchesListenerWithPortField() {
            assertViolation(exampleDetails(), ListenerWithPortHandler.class, SampleRepository.class);
        }

        @Test
        @DisplayName("規則は、@Scheduled のクラスが呼ぶ集約のメソッドに当たる")
        void ruleMatchesScheduledJobCallingAggregate() {
            assertThat(exampleDetails())
                    .filteredOn(detail -> detail.contains(JobCallsAggregateJob.class.getName())
                            && detail.contains(SampleAggregate.class.getName()))
                    .isNotEmpty();
        }

        @Test
        @DisplayName("規則は、独自のリスナーのアノテーション（メタアノテーション）を付けたクラスの port に当たる")
        void ruleMatchesCustomListenerAnnotation() {
            assertViolation(exampleDetails(), CustomListenerHandler.class, SampleRepository.class);
        }

        @Test
        @DisplayName("規則は、@Scheduled を 2 つ付けたメソッドを持つクラスの port に当たる")
        void ruleMatchesRepeatedScheduled() {
            assertViolation(exampleDetails(), RepeatedScheduleJob.class, SampleRepository.class);
        }

        @Test
        @DisplayName("規則は、リスナーのメソッドを継承した子のクラスの port に当たる")
        void ruleMatchesInheritedListener() {
            assertViolation(exampleDetails(), InheritedHandler.class, SampleRepository.class);
        }

        @Test
        @DisplayName("規則は、対象のクラスの入れ子のクラスの port に当たる")
        void ruleMatchesNestedClass() {
            assertViolation(exampleDetails(), NestedClassHandler.Inner.class, SampleRepository.class);
        }

        @Test
        @DisplayName("規則は、対象のクラスの入れ子のクラスの集約に当たる")
        void ruleMatchesNestedClassAggregate() {
            assertViolation(exampleDetails(), NestedClassHandler.AggregateInner.class, SampleAggregate.class);
        }

        @Test
        @DisplayName("規則は、default メソッドのリスナーを持つインターフェースを実装したクラスの port に当たる")
        void ruleMatchesListenerInterfaceDefaultMethod() {
            assertViolation(exampleDetails(), DefaultMethodListenerHandler.class, SampleRepository.class);
        }

        @Test
        @DisplayName("規則は、domain の port（名前が Repository でない）に当たる")
        void ruleMatchesDomainPort() {
            assertViolation(exampleDetails(), DomainPortJob.class, TaxDirectory.class);
        }

        @Test
        @DisplayName("規則は、集約でない entity に当たる")
        void ruleMatchesEntity() {
            assertViolation(exampleDetails(), EntityHandler.class, SampleEntity.class);
        }

        @Test
        @DisplayName("規則は、集約の入れ子の型に当たる")
        void ruleMatchesAggregateNestedType() {
            assertViolation(exampleDetails(), NestedAggregateHandler.class, SampleAggregate.Snapshot.class);
        }

        @Test
        @DisplayName("規則は、集約の基底クラスを継承した集約に当たる")
        void ruleMatchesAggregateBaseClass() {
            assertViolation(exampleDetails(), BaseClassAggregateHandler.class, SampleBaseAggregate.class);
        }

        @Test
        @DisplayName("規則は、service と設定の型と Clock だけを使うジョブには当たらない")
        void ruleDoesNotMatchJobUsingAllowedTypes() {
            assertNoViolation(exampleDetails(), AllowedJob.class);
        }

        @Test
        @DisplayName("規則は、イベントの型と識別子を使うハンドラーに当たらない（イベントの型のメソッドの引数に集約があっても）")
        void ruleDoesNotMatchHandlerUsingEventType() {
            assertNoViolation(exampleDetails(), AllowedHandler.class);
        }

        @Test
        @DisplayName("規則は、アノテーションのない service が使う port には当たらない")
        void ruleDoesNotMatchPlainService() {
            assertNoViolation(exampleDetails(), SampleService.class);
        }

        @Test
        @DisplayName("規則の対象は、リスナーか @Scheduled のメソッドを持つクラスだけ（継承したものを含む）")
        void ruleTargetsOnlyClassesWithListenerOrScheduledMethods() {
            // 準備：例のうち、リスナーかジョブのメソッドを持つクラス
            JavaClasses examples = moduleExamples();
            List<String> targets = classesWith(examples, method -> isListenerMethod(method) || isScheduledMethod(method)).stream()
                    .map(JavaClass::getSimpleName).toList();

            // 確認：メソッドを持たない service と集約は、対象に含まれない
            assertThat(targets).contains(ListenerWithPortHandler.class.getSimpleName(), InheritedHandler.class.getSimpleName())
                    .doesNotContain(SampleService.class.getSimpleName(), SampleAggregate.class.getSimpleName());
        }
    }

    @Nested
    @DisplayName("名前")
    class Names {

        @Test
        @DisplayName("リスナーのメソッドを持つクラスは Handler、@Scheduled のメソッドを持つクラスは Job で終わる")
        void handlersAndJobsAreNamedByRole() {
            // 準備：本番のクラスに、リスナーとジョブのそれぞれが 1 件以上ある（config/event を含む）
            JavaClasses classes = ProductionClasses.all();
            ProductionClasses.requireNotEmpty(declaringClasses(classes, HandlerAndJobTest::isListenerMethod), "リスナーのメソッドを宣言したクラス");
            ProductionClasses.requireNotEmpty(declaringClasses(classes, HandlerAndJobTest::isScheduledMethod), "@Scheduled のメソッドを宣言したクラス");

            // 操作と確認：名前の合わないクラスがない
            assertThat(nameViolations(classes)).isEmpty();
        }

        @Test
        @DisplayName("規則は、@ApplicationModuleListener のメソッドを持つ XxxListener に当たる")
        void ruleMatchesListenerSuffix() {
            assertThat(exampleNameViolations()).contains(OrderListener.class.getName());
        }

        @Test
        @DisplayName("規則は、@Scheduled のメソッドを持つ XxxScheduler に当たる")
        void ruleMatchesSchedulerSuffix() {
            assertThat(exampleNameViolations()).contains(ReportScheduler.class.getName());
        }

        @Test
        @DisplayName("規則は、XxxHandler の入れ子のクラス Listener が持つリスナーのメソッドに当たる")
        void ruleMatchesNestedListener() {
            assertThat(exampleNameViolations()).contains(OutcomeHandler.Listener.class.getName());
        }

        @Test
        @DisplayName("規則は、名前の合わない例だけに当たる")
        void ruleMatchesOnlyMisnamedExamples() {
            assertThat(exampleNameViolations()).containsExactlyInAnyOrder(
                    OrderListener.class.getName(), ReportScheduler.class.getName(), OutcomeHandler.Listener.class.getName(),
                    BothHandler.class.getName(), BothJob.class.getName());
        }

        @Test
        @DisplayName("規則は、リスナーと @Scheduled のメソッドを両方持つ XxxHandler と XxxJob に当たる")
        void ruleMatchesClassWithBothRoles() {
            assertThat(exampleNameViolations()).contains(BothHandler.class.getName(), BothJob.class.getName());
        }

        @Test
        @DisplayName("規則は、アノテーションを持たない XxxHandler には当たらない")
        void ruleDoesNotMatchHandlerWithoutAnnotation() {
            assertThat(exampleNameViolations()).doesNotContain(PlainHandler.class.getName());
        }

        @Test
        @DisplayName("規則は、リスナーのアノテーション自体の型には当たらない")
        void ruleDoesNotMatchAnnotationType() {
            assertThat(exampleNameViolations()).doesNotContain(MarkedListener.class.getName());
        }

        @Test
        @DisplayName("規則は、ジョブの入れ子の設定の型と、名前の合う Handler と Job には当たらない")
        void ruleDoesNotMatchNestedPropertiesAndProperNames() {
            assertThat(exampleNameViolations()).doesNotContain(
                    ProperJob.Properties.class.getName(), ProperJob.class.getName(), ProperHandler.class.getName());
        }
    }

    // ============================== 準備の補助 ==============================

    /**
     * 依存の違反の例に、規則を当てたときの違反の詳細を返す。
     *
     * @return 違反の詳細
     */
    private static List<String> exampleDetails() {
        return dependencyRule(EXAMPLE_MODULE_PACKAGE).evaluate(moduleExamples()).getFailureReport().getDetails();
    }

    /**
     * 依存の違反の例のクラス（入れ子のクラスを含む）を読み込む。
     *
     * @return 例のクラス
     */
    private static JavaClasses moduleExamples() {
        return new ClassFileImporter().importClasses(
                AllowedHandler.class, AllowedJob.class, BaseClassAggregateHandler.class, BaseHandler.class,
                AllowedJob.Properties.class, CustomListener.class, CustomListenerHandler.class,
                DefaultMethodListener.class, DefaultMethodListenerHandler.class, DomainPortJob.class,
                EntityHandler.class, InheritedHandler.class, JobCallsAggregateJob.class, ListenerWithPortHandler.class,
                NestedAggregateHandler.class, NestedClassHandler.class, NestedClassHandler.Inner.class,
                NestedClassHandler.AggregateInner.class,
                RepeatedScheduleJob.class, SampleService.class, SampleView.class, SampleRepository.class,
                SampleAggregate.class, SampleAggregate.Snapshot.class, SampleBaseAggregate.class,
                SampleCreatedEvent.class, SampleEntity.class, SampleId.class, TaxDirectory.class);
    }

    /**
     * 名前の違反の例に、規則を当てたときの、名前の合わないクラスの名前を返す。
     *
     * @return 名前の合わないクラスの名前
     */
    private static List<String> exampleNameViolations() {
        return nameViolations(new ClassFileImporter().importClasses(
                BothHandler.class, BothJob.class, MarkedListener.class, OrderListener.class, OutcomeHandler.class, OutcomeHandler.Listener.class,
                PlainHandler.class, ProperHandler.class, ProperJob.class, ProperJob.Properties.class,
                ReportScheduler.class));
    }

    // ============================== 規則の補助 ==============================

    /**
     * ハンドラーとジョブが、port、集約、entity に依存しない規則を返す。
     *
     * <p>対象は、モジュールの中の、リスナーか {@code @Scheduled} のメソッドを持つクラスと、その入れ子のクラス。
     *
     * @param modulePackage モジュールのパッケージ（モジュールの名前を除く）
     * @return 規則
     */
    private static ArchRule dependencyRule(String modulePackage) {
        return noClasses()
                .that(DescribedPredicate.describe("are handlers or jobs", HandlerAndJobTest::isHandlerOrJobClass))
                .should().dependOnClassesThat(DescribedPredicate.describe(
                        "are ports, aggregates or entities", target -> isForbiddenTarget(target, modulePackage)));
    }

    /**
     * 名前の合わないクラスの名前を返す。
     *
     * <p>リスナーのメソッドを宣言したクラスは Handler、{@code @Scheduled} のメソッドを宣言したクラスは Job で終わる必要がある。
     * メソッドを宣言したクラス自身の名前を見る（入れ子のクラスは、外側でなく、自分の名前）。
     *
     * @param classes 調べるクラス
     * @return 名前の合わないクラスの名前（名前の順）
     */
    private static List<String> nameViolations(JavaClasses classes) {
        return classes.stream()
                .filter(HandlerAndJobTest::isMisnamed)
                .map(JavaClass::getName)
                .sorted()
                .toList();
    }

    /**
     * クラスの名前が、持つメソッドの役割に合わないかを返す。
     *
     * @param javaClass クラス
     * @return リスナーのメソッドを宣言して Handler で終わらない、または {@code @Scheduled} のメソッドを宣言して Job で終わらないなら true
     */
    private static boolean isMisnamed(JavaClass javaClass) {
        boolean misnamedListener = declares(javaClass, HandlerAndJobTest::isListenerMethod)
                && !javaClass.getSimpleName().endsWith(HANDLER_SUFFIX);
        boolean misnamedJob = declares(javaClass, HandlerAndJobTest::isScheduledMethod)
                && !javaClass.getSimpleName().endsWith(JOB_SUFFIX);
        return misnamedListener || misnamedJob;
    }

    /**
     * クラスが、ハンドラーかジョブのクラスか（自分か外側のクラスが対象）を返す。
     *
     * <p>入れ子のクラスは、外側のクラスが対象なら対象にする。
     *
     * @param javaClass クラス
     * @return 自分か外側のクラスが、リスナーか {@code @Scheduled} のメソッドを持つなら true
     */
    private static boolean isHandlerOrJobClass(JavaClass javaClass) {
        return EnclosingClasses.anySelfOrEnclosing(javaClass,
                current -> hasMethod(current, method -> isListenerMethod(method) || isScheduledMethod(method)));
    }

    /**
     * 依存してはいけない先かを返す。
     *
     * @param target        依存先のクラス
     * @param modulePackage モジュールのパッケージ（モジュールの名前を除く）
     * @return application の port、domain の port、集約（入れ子の型を含む）、entity なら true
     */
    private static boolean isForbiddenTarget(JavaClass target, String modulePackage) {
        return isPort(target, modulePackage) || isAggregateOrNested(target) || target.isAnnotatedWith(Entity.class);
    }

    /**
     * クラスが port のパッケージにあるかを返す。
     *
     * @param javaClass     クラス
     * @param modulePackage モジュールのパッケージ（モジュールの名前を除く）
     * @return application の port のパッケージか、domain の下の port のパッケージなら true
     */
    private static boolean isPort(JavaClass javaClass, String modulePackage) {
        return JavaClass.Predicates.resideInAnyPackage(modulePackage + ".*.application.port..", modulePackage + ".*.domain..port..")
                .test(javaClass);
    }

    /**
     * クラスが集約か、集約の入れ子の型かを返す。
     *
     * <p>集約は、jMolecules の {@code @AggregateRoot} を付けたクラスか、集約の基底クラスを継承したクラス。
     *
     * @param javaClass クラス
     * @return 自分か外側のクラスが集約なら true
     */
    private static boolean isAggregateOrNested(JavaClass javaClass) {
        return EnclosingClasses.anySelfOrEnclosing(javaClass,
                current -> current.isAnnotatedWith(org.jmolecules.ddd.annotation.AggregateRoot.class)
                        || current.isAssignableTo(AggregateRoot.class));
    }

    /**
     * 条件に合うメソッドを持つクラスを返す（継承したメソッドを含む）。
     *
     * @param classes 調べるクラス
     * @param method  メソッドの条件
     * @return 条件に合うメソッドを持つクラス
     */
    private static List<JavaClass> classesWith(JavaClasses classes, Predicate<JavaMethod> method) {
        return classes.stream().filter(javaClass -> hasMethod(javaClass, method)).toList();
    }

    /**
     * 条件に合うメソッドを自分で宣言したクラスを返す。
     *
     * @param classes 調べるクラス
     * @param method  メソッドの条件
     * @return 条件に合うメソッドを宣言したクラス
     */
    private static List<JavaClass> declaringClasses(JavaClasses classes, Predicate<JavaMethod> method) {
        return classes.stream().filter(javaClass -> declares(javaClass, method)).toList();
    }

    /**
     * クラスが、条件に合うメソッドを持つかを返す（継承したメソッドを含む）。
     *
     * @param javaClass クラス
     * @param method    メソッドの条件
     * @return 持つなら true
     */
    private static boolean hasMethod(JavaClass javaClass, Predicate<JavaMethod> method) {
        return javaClass.getAllMethods().stream().anyMatch(method);
    }

    /**
     * クラスが、条件に合うメソッドを自分で宣言したかを返す。
     *
     * @param javaClass クラス
     * @param method    メソッドの条件
     * @return 宣言したなら true
     */
    private static boolean declares(JavaClass javaClass, Predicate<JavaMethod> method) {
        return javaClass.getMethods().stream().anyMatch(method);
    }

    /**
     * メソッドが、リスナーのメソッドかを返す。
     *
     * @param method メソッド
     * @return {@code @EventListener} を直接か、メタアノテーションとして付けたなら true
     */
    private static boolean isListenerMethod(JavaMethod method) {
        return method.isAnnotatedWith(EventListener.class) || method.isMetaAnnotatedWith(EventListener.class);
    }

    /**
     * メソッドが、{@code @Scheduled} のメソッドかを返す。
     *
     * <p>複数付けた {@code @Scheduled} は、クラスファイルでは {@code @Schedules} になるので、それも含める。
     *
     * @param method メソッド
     * @return {@code @Scheduled} か {@code @Schedules} を直接か、メタアノテーションとして付けたなら true
     */
    private static boolean isScheduledMethod(JavaMethod method) {
        return method.isAnnotatedWith(Scheduled.class) || method.isAnnotatedWith(Schedules.class)
                || method.isMetaAnnotatedWith(Scheduled.class) || method.isMetaAnnotatedWith(Schedules.class);
    }
}
