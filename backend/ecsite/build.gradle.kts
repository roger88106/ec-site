import net.ltgt.gradle.errorprone.CheckSeverity
import net.ltgt.gradle.errorprone.errorprone
import nu.studer.gradle.jooq.JooqGenerate
import org.flywaydb.core.Flyway
import org.gradle.api.tasks.Internal
import org.gradle.api.tasks.PathSensitivity
import org.gradle.process.CommandLineArgumentProvider
import org.jooq.meta.jaxb.ForcedType
import org.jooq.meta.jaxb.Logging
import org.jooq.meta.jaxb.SchemaMappingType
import org.testcontainers.postgresql.PostgreSQLContainer
import org.testcontainers.utility.DockerImageName
import java.util.zip.ZipFile

/*
 * EC Site バックエンド - ビルド構成定義 (Gradle Kotlin DSL)
 *
 * ※バージョン番号などの定義はすべて gradle/libs.versions.toml で管理する。
 */

buildscript {
    repositories {
        mavenCentral()
    }
    dependencies {
        // jOOQ コード生成用：使い捨ての PostgreSQL を起動し、Flyway でマイグレーションを適用する
        classpath(libs.testcontainers.postgresql)
        classpath(libs.buildscript.flyway.core)
        classpath(libs.buildscript.flyway.database.postgresql)
        classpath(libs.buildscript.postgresql)
    }
}

plugins {
    java
    idea
    alias(libs.plugins.spring.boot)
    alias(libs.plugins.spring.dependency.management)
    alias(libs.plugins.jooq)
    alias(libs.plugins.openapi.generator)
    alias(libs.plugins.dependency.license.report)
    alias(libs.plugins.errorprone)
    alias(libs.plugins.pitest)
    alias(libs.plugins.cpd)
    jacoco
    checkstyle
    // mock を包むテスト用の実装など、単体テストと統合テストで共有するもの（src/testFixtures）
    `java-test-fixtures`
}

group = "com.ecsite"
version = "0.0.1-SNAPSHOT"

// Boot BOM が管理する jOOQ のバージョンをカタログのバージョンで上書きする
extra["jooq.version"] = libs.versions.jooq.get()

java {
    toolchain {
        // JDK のバージョンは、リポジトリのルートの .java-version の 1 か所に書く（CI の setup-java も読む）
        languageVersion.set(JavaLanguageVersion.of(file("../../.java-version").readText().trim()))
    }
}

repositories {
    mavenCentral()
}

dependencyManagement {
    imports {
        mavenBom(libs.spring.modulith.bom.get().toString())
        mavenBom(libs.jmolecules.bom.get().toString())
        mavenBom(libs.awssdk.bom.get().toString())
    }
}

// -----------------------------------------------------------------------------
// source set
//   src/test            : 単体（純 JVM、Docker 不要）
//   src/integrationTest : 統合（Spring コンテキスト + Testcontainers、Docker 必須）
//   ※ dependencies より前に定義すること
// -----------------------------------------------------------------------------
sourceSets {
    create("integrationTest") {
        compileClasspath += sourceSets.main.get().output + sourceSets.test.get().output
        runtimeClasspath += sourceSets.main.get().output + sourceSets.test.get().output
    }
    // src/tools : 開発で流すツール（地域の最初のデータを作る）。本番の jar に入れない
    create("tools") {
        compileClasspath += sourceSets.main.get().output + sourceSets.main.get().compileClasspath
        runtimeClasspath += sourceSets.main.get().output + sourceSets.main.get().runtimeClasspath
    }
    // src/errorprone : 独自の Error Prone の検査（EntityEqualityAssertion）。本番の jar に入れない。
    //   出力を errorprone の構成に加え（下の dependencies）、テストのソースセットのコンパイルで動かす。単体テストのクラスパスにも加え、検査のテストが読む
    create("errorprone")
    // tools の郵便番号の CSV を読む処理を単体テストで確認するため、単体テストのクラスパスに tools の出力を加える
    // （カバレッジと mutation の対象は main のままで、tools は含まない）
    test {
        compileClasspath += sourceSets["tools"].output
        runtimeClasspath += sourceSets["tools"].output
        compileClasspath += sourceSets["errorprone"].output
        runtimeClasspath += sourceSets["errorprone"].output
    }
}

configurations["integrationTestImplementation"].extendsFrom(configurations.testImplementation.get())
configurations["integrationTestRuntimeOnly"].extendsFrom(configurations.testRuntimeOnly.get())

// IntelliJ に integrationTest をテストソースとして認識させる（@Autowired 等の Spring 補助が有効になる）
idea {
    module {
        testSources.from(sourceSets["integrationTest"].java.srcDirs)
        testResources.from(sourceSets["integrationTest"].resources.srcDirs)
    }
}

// -----------------------------------------------------------------------------
// 依存関係
// -----------------------------------------------------------------------------
dependencies {
    // --- Spring Boot ---
    implementation(libs.spring.boot.starter.webmvc)
    implementation(libs.spring.boot.starter.validation)
    // 外部の HTTP の呼び出し（画像の変換の imgproxy）。トレースとメトリクスが付く RestClient.Builder を使う
    implementation(libs.spring.boot.starter.restclient)
    // 認証（OAuth 2.0 の Resource Server。運営者・会員の access token を検証する）
    implementation(libs.spring.boot.starter.security.oauth2.resource.server)
    // --- 可観測性（バックエンドのアーキテクチャの「水平スケール」） ---
    // ヘルスチェック（liveness / readiness）、メトリクス（Prometheus）
    implementation(libs.spring.boot.starter.actuator)
    runtimeOnly(libs.micrometer.registry.prometheus)
    // 分散トレーシング（Brave + Zipkin）。エラーレスポンスの traceId にも使う
    implementation(libs.spring.boot.starter.zipkin)

    // --- モジュラーモノリス（バックエンドのアーキテクチャの「モジュラーモノリス」） ---
    implementation(libs.bundles.spring.modulith)

    // --- メモリのキャッシュ（Caffeine。件数の上限と期限を付けて持つ） ---
    implementation(libs.caffeine)

    // --- 定期ジョブの分散ロック（ShedLock。ロックは PostgreSQL のテーブルに持つ） ---
    implementation(libs.shedlock.spring)
    implementation(libs.shedlock.provider.jdbc.template)

    // --- 決済サービス（Stripe。mock のときも入るが、呼ばない） ---
    implementation(libs.stripe.java)

    // --- メール（出荷通知メール。SMTP で送る） ---
    implementation(libs.spring.boot.starter.mail)

    // --- API（OpenAPI の生成コード） ---
    implementation(libs.jackson.databind.nullable)

    // --- データベース ---
    implementation(libs.spring.boot.starter.jooq)
    implementation(libs.spring.boot.starter.flyway)
    implementation(libs.flyway.database.postgresql)
    // 制約違反の制約名を取り出すため、コンパイル時にも使う（ConstraintViolationTranslator）
    implementation(libs.postgresql)
    jooqGenerator(libs.postgresql)

    // --- 画像のファイル（S3 API） ---
    implementation(libs.awssdk.s3)

    // --- コード生成（Lombok） ---
    // main だけに入れる。テストの configuration には加えない（バックエンドの書き方の「Lombok は main だけ」。テストで使うとコンパイルが失敗する）
    compileOnly(libs.lombok)
    annotationProcessor(libs.lombok)

    // --- 設定の値の型の一覧（META-INF/spring-configuration-metadata.json。@DefaultValue の既定値を含む） ---
    // 環境変数の文書の既定値との照合（scripts/ci/backend/config-defaults.mjs）が読む
    annotationProcessor(libs.spring.boot.configuration.processor)

    // --- 静的解析（Error Prone。全てのソースセットのコンパイルで動く） ---
    errorprone(libs.errorprone.core)
    errorprone(libs.nullaway)
    // 独自の検査（src/errorprone）。検査の本体を書くソースセットは、Error Prone の API でコンパイルする
    errorprone(sourceSets["errorprone"].output)
    "errorproneImplementation"(libs.errorprone.check.api)
    // errorprone の構成は自分の出力を含むので、errorprone のソースセット自身の annotationProcessor は、そこから継がない（循環を断つ）
    configurations.named("errorproneAnnotationProcessor") { setExtendsFrom(emptyList()) }
    // @Nullable（org.jspecify.annotations.Nullable）。Spring が間接で持つが、直接使うので明示する。
    // test などの classpath にも必要なので、compileOnly でなく implementation にする
    implementation(libs.jspecify)

    // --- テストのコードの重複の検出（PMD の CPD） ---
    // CPD は Java だけ見る。既定の pmd-dist は全ての言語の部品（約 40 個）を引くので、Java の部品だけにする（pmd-core は pmd-java から入る）
    "cpd"(libs.pmd.java)

    // --- DDD（ドメインのオブジェクトの明示。バックエンドのアーキテクチャの「モジュール内のアーキテクチャレベル」） ---
    implementation(libs.bundles.jmolecules)

    // --- テスト：共有（testFixtures。エラーの種類の検査が契約の YAML と応答の JSON を読む） ---
    testFixturesImplementation(libs.spring.core)
    testFixturesImplementation(libs.json.path)
    testFixturesImplementation(libs.snakeyaml)
    testFixturesImplementation(libs.jspecify)
    // テスト用の実装が識別子の型を使う。その共通の interface は jMolecules の Identifier を継承するので、コンパイルに必要
    testFixturesImplementation(libs.jmolecules.ddd)

    // --- テスト：単体 ---
    testImplementation(libs.spring.boot.starter.test)
    testImplementation(libs.spring.modulith.starter.test)
    testRuntimeOnly(libs.junit.platform.launcher)
    // 独自の検査のテスト（CompilationTestHelper）。検査の API と本体は、test のクラスパスにも必要になる
    testImplementation(libs.errorprone.check.api)
    // 補助が間接に依存する JUnit 4 は、テストのコンパイルのクラスパスに入れない（誤って org.junit.Test を import したテストが、
    // コンパイルを通って実行されないのを防ぐ）。補助の実行には必要なので、実行のクラスパスだけに加える
    testImplementation(libs.errorprone.test.helpers) {
        exclude(group = "junit", module = "junit")
    }
    testRuntimeOnly(libs.junit4)

    // --- テスト：統合 ---
    "integrationTestImplementation"(testFixtures(project))
    "integrationTestImplementation"(libs.spring.boot.testcontainers)
    "integrationTestImplementation"(libs.testcontainers.postgresql)
    "integrationTestImplementation"(libs.spring.boot.starter.webmvc.test)
    "integrationTestImplementation"(libs.spring.boot.starter.security.test)
    "integrationTestImplementation"(libs.spring.boot.micrometer.tracing.test)
    "integrationTestImplementation"(libs.spring.boot.micrometer.metrics.test)
}

// -----------------------------------------------------------------------------
// テスト task
//   ./gradlew test             → 単体のみ
//   ./gradlew integrationTest  → 統合のみ
//   ./gradlew check / build    → 両方
// -----------------------------------------------------------------------------
// 単体テストの JVM のヒープ。test と pitest の両方が通る最小の値に余裕を加えた値。ArchUnit のテストは、本番のクラスを補助 ProductionClasses から 1 回だけ読む
val unitTestMaxHeap = "768m"

// jOOQ の生成の対象にする schema（モジュールごと）。Flyway の履歴（public）は対象外。
// SchemaOwnershipTest が、モジュールと schema の対応（SCHEMA_BY_MODULE）と照合する。下の「jOOQ コード生成」でも使う
val jooqSchemas = listOf("common", "tax", "catalog", "media", "inventory", "cart", "ordering", "member", "payment", "shipping", "notification", "reporting", "region")

// 単体テストの JVM の systemProperty。test の task と pitest で同じ値を使う（ないと、設定を読むテストが PIT で失敗する）。
//   openapi.dir：契約テスト（AdminApiPermissionContractTest など）が読む OpenAPI の置き場所
//   keycloak.realms.dir：契約テスト（AdminRealmPermissionContractTest など）が読む realm の設定の置き場所
//   repo.root：リポジトリのルート。文書と比べるテスト（ModuleDiagramTest、ProductionClassesTest、PackageSizeTest）が、
//     ソースに書いた相対パスで文書を読む（Contracts.path）。文書のパスを渡さないのは、Windows では system property の日本語が文字化けするため
//   test-classes.dirs：単体テストと統合テストのクラスの置き場所。テストの書き方の検査（TestNameTest など）が読む（TestCodeClasses）
//   jooq.schemas：jOOQ の schema の一覧（コロン区切り。PIT は jvmArgs をカンマで分けるので、カンマを使わない）。SchemaOwnershipTest が読む
// API の契約の正本（OpenAPI）の置き場所。テストが読むほか、下の「OpenAPI からのコード生成」でも使う
val openApiDir = layout.projectDirectory.dir("../../api/openapi")
val keycloakRealmsDir = file("../../docker/keycloak/realms")
val unitTestPathProperties = mapOf(
    "openapi.dir" to openApiDir.asFile.absolutePath,
    "keycloak.realms.dir" to keycloakRealmsDir.absolutePath,
    "repo.root" to file("../..").absolutePath,
    "test-classes.dirs" to (sourceSets.test.get().output.classesDirs + sourceSets["integrationTest"].output.classesDirs).asPath,
)
val jooqSchemasProperty = jooqSchemas.joinToString(":")
val unitTestSystemProperties = unitTestPathProperties + ("jooq.schemas" to jooqSchemasProperty)

// 絶対パスの system property を JVM の引数にする。値の絶対パスは、task の入力に入れない（作業ツリーが違うと、同じ入力でもキャッシュのキーが変わるため）。
// 読むファイルは、task に inputs.file などで宣言する
class AbsolutePathArguments(@get:Internal val properties: Provider<Map<String, String>>) : CommandLineArgumentProvider {
    override fun asArguments(): Iterable<String> = properties.get().map { (key, value) -> "-D$key=$value" }
}

// Error Prone の検査を JVM の中で動かすテスト（CompilationTestHelper）と、javac の内部の API を使う検査の本体のコンパイルに必要な、jdk.compiler のパッケージの export。
// test の task と pitest で同じ値を使う
val javacInternalPackages = listOf("api", "file", "main", "model", "parser", "processing", "tree", "util", "code", "comp")
val javacExportArgs = javacInternalPackages.flatMap { listOf("--add-exports", "jdk.compiler/com.sun.tools.javac.$it=ALL-UNNAMED") }
val javacOpenArgs = listOf("code", "comp").flatMap { listOf("--add-opens", "jdk.compiler/com.sun.tools.javac.$it=ALL-UNNAMED") }

// 単体テストが読む契約・realm の設定・文書・テストのソースと統合テストのクラスを、task の入力に宣言する（変わったときにテストと PIT を再実行するため）。
// 統合テストのクラスは、テストの書き方の検査が読むので、そのコンパイルに依存する。
// パスは相対で比べる（作業ツリーの場所が違っても、同じ入力ならキャッシュを使うため）
fun Task.declareUnitTestInputs() {
    dependsOn("integrationTestClasses")
    inputs.files(sourceSets["integrationTest"].output.classesDirs).withPathSensitivity(PathSensitivity.RELATIVE)
    inputs.dir(openApiDir).withPathSensitivity(PathSensitivity.RELATIVE)
    inputs.dir(keycloakRealmsDir).withPathSensitivity(PathSensitivity.RELATIVE)
    inputs.files(fileTree("../../docs/02-設計") { include("*.md") }).withPathSensitivity(PathSensitivity.RELATIVE)
    inputs.file("../../docs/03-機能仕様/glossary.md").withPathSensitivity(PathSensitivity.RELATIVE)
    inputs.file("../../docs/05-開発規則/backend-coding.md").withPathSensitivity(PathSensitivity.RELATIVE)
    // テストの書き方の検査（ProductionClassesTest など）が、テストのソースを読む
    listOf("test", "integrationTest", "testFixtures").forEach { name ->
        inputs.dir("src/$name/java").withPathSensitivity(PathSensitivity.RELATIVE)
    }
}

tasks.named<Test>("test") {
    useJUnitPlatform()
    maxHeapSize = unitTestMaxHeap
    jvmArgs(javacExportArgs + javacOpenArgs)
    systemProperty("jooq.schemas", jooqSchemasProperty)
    jvmArgumentProviders.add(AbsolutePathArguments(provider { unitTestPathProperties }))
    declareUnitTestInputs()
    // -PupdateDocs を付けると、ModuleDiagramTest が比べずに文書の図を書き直す（PIT には渡さない）
    if (project.hasProperty("updateDocs")) {
        systemProperty("ecsite.update-docs", "true")
        outputs.upToDateWhen { false }
    }
}

// コンテナのイメージのバージョンの正本。統合テスト（ComposeImages）と jOOQ のコード生成は、ここからイメージを読む。
// Dependabot が compose を更新すると、両方が同じバージョンになる
val composeFile: File = file("../../docker/compose.yaml")

/** compose の `image: <名前>:<バージョン>` の行から、名前が一致するイメージを返す */
fun composeImage(name: String): String =
    composeFile.readLines().map { it.trim() }.filter { it.startsWith("image:") }
        .map { it.removePrefix("image:").trim() }
        .firstOrNull { it.substringBeforeLast(':') == name }
        ?: throw GradleException("docker/compose.yaml に $name のイメージがない")

val integrationTest = tasks.register<Test>("integrationTest") {
    description = "統合テストを実行する（Docker 必須）"
    group = "verification"
    testClassesDirs = sourceSets["integrationTest"].output.classesDirs
    classpath = sourceSets["integrationTest"].runtimeClasspath
    useJUnitPlatform()
    val postalCodesFile = file("src/tools/resources/region/postal-codes.txt")
    val bootJarFile = tasks.bootJar.flatMap { it.archiveFile }
    // 絶対パスは task の入力に入れず、読むファイルを下で宣言する
    jvmArgumentProviders.add(AbsolutePathArguments(provider {
        mapOf(
            // 契約の補助（Contracts）が読む置き場所：店舗 API の token の契約のテストが読む OpenAPI、IdP の設定の統合テスト（KeycloakIntegrationTest）が Keycloak に取り込む realm の設定とテーマ
            "openapi.dir" to openApiDir.asFile.absolutePath,
            "keycloak.realms.dir" to keycloakRealmsDir.absolutePath,
            "keycloak.theme.dir" to file("../../docker/keycloak/themes/ec-site").absolutePath,
            // リポジトリのルート。コンテナのイメージの補助（ComposeImages）が docker/compose.yaml を読む
            "repo.root" to file("../..").absolutePath,
            // 地域の最初のデータの郵便番号の一覧（RegionApiTest が件数を照合する）
            "region.postal-codes" to postalCodesFile.absolutePath,
            // 本番の jar の起動の統合テスト（ProductionJarStartupTest）が別のプロセスで起動する jar
            "ecsite.boot-jar" to bootJarFile.get().asFile.absolutePath,
        )
    }))
    inputs.file(composeFile).withPathSensitivity(PathSensitivity.RELATIVE)
    inputs.file(postalCodesFile).withPathSensitivity(PathSensitivity.RELATIVE)
    inputs.dir("../../docker/keycloak").withPathSensitivity(PathSensitivity.RELATIVE)
    inputs.dir(openApiDir).withPathSensitivity(PathSensitivity.RELATIVE)
    inputs.file(bootJarFile).withPathSensitivity(PathSensitivity.RELATIVE)
    shouldRunAfter(tasks.test)

    // 統合テストのフォーク（JVM）の数。各フォークがテストのコンテナを 1 回ずつ起動するので、手元の既定は 1。
    // CI で時間が短くなるときだけ、-PintegrationTestForks=2 で増やす
    maxParallelForks = providers.gradleProperty("integrationTestForks").map { it.toInt() }.orElse(1).get()

    // 統合テストを複数のジョブに分けて流す：-PintegrationTestShard=<番号>/<総数>（例 1/2）。
    // プロパティがなければ全てを流す（手元の既定）
    providers.gradleProperty("integrationTestShard").orNull?.let { spec ->
        val (index, count) = parseShard(spec)
        exclude { element -> !element.isDirectory && shardOf(element.path, count) != index }
    }
}

tasks.check { dependsOn(integrationTest) }

// -----------------------------------------------------------------------------
// 統合テストの分け方（CI でジョブを分けて同時に流して、全体の時間を短くする）
//   テストクラスの完全修飾名の hash で決める。内部クラス（Outer$Inner）は外のクラスと同じ側に入る。
//   名前だけで決まるので、テストクラスを追加しても設定を変えなくてよい。全てのクラスがちょうど 1 つの側に入る。
//   側の時間が離れたときは、shardOf の salt を変えて分け方を変える
//   ./gradlew integrationTestShards -PintegrationTestShardCount=<数>  → 各側に入るクラスの一覧（Docker 不要）
//   CI で分ける数は ci.yml の matrix（backend-integration の shard）だけで決まる。ここに既定の数を置かない
// -----------------------------------------------------------------------------
/** "1/2" → (0, 2)。番号は 1 から数え、内部では 0 から数える */
fun parseShard(spec: String): Pair<Int, Int> {
    val match = Regex("([0-9]+)/([0-9]+)").matchEntire(spec)
        ?: throw GradleException("integrationTestShard は <番号>/<総数> で指定する（例 1/2）：$spec")
    val index = match.groupValues[1].toInt()
    val count = match.groupValues[2].toInt()
    if (count < 1 || index < 1 || index > count) {
        throw GradleException("integrationTestShard の番号は 1〜総数：$spec")
    }
    return (index - 1) to count
}

/** クラスのファイル（com/ecsite/Foo$Bar.class）またはソース（com/ecsite/Foo.java）の相対パスが入る側（0 から数える） */
fun shardOf(path: String, count: Int): Int {
    val outer = path.removeSuffix(".class").removeSuffix(".java").substringBefore('$').replace('/', '.')
    val salt = "xs" // 時間の差が大きいときに変える（"xs" は 3 つに分けたときの、CI のクラスごとの時間の合計がほぼ等しくなる値）
    // String.hashCode の下位ビットは文字の偶奇に偏るので（2 つに分けると偏る）、混ぜてから割る
    val mixed = (salt + outer).hashCode() * -1640531535
    return Math.floorMod(mixed xor (mixed ushr 15), count)
}

tasks.register("integrationTestShards") {
    description = "統合テストの各側に入るテストクラスの一覧を出す（Docker 不要）"
    group = "verification"
    val sourceRoot = layout.projectDirectory.dir("src/integrationTest/java")
    val shardCount = providers.gradleProperty("integrationTestShardCount").map { it.toInt() }
    inputs.dir(sourceRoot)
    doLast {
        val root = sourceRoot.asFile
        val count = shardCount.orNull
            ?: throw GradleException("分ける数を -PintegrationTestShardCount=<数> で指定する（CI の数は ci.yml の backend-integration の shard の一覧の長さ）")
        val classes = root.walkTopDown().filter { it.isFile && (it.nameWithoutExtension.endsWith("Test") || it.nameWithoutExtension.endsWith("Tests")) }
            .map { it.relativeTo(root).invariantSeparatorsPath.removeSuffix(".java").replace('/', '.') }
            .sorted().toList()
        val shards = classes.groupBy { shardOf(it, count) }
        for (index in 0 until count) {
            val members = shards[index].orEmpty()
            println("shard ${index + 1}/$count: ${members.size} classes")
            members.forEach { println("  $it") }
        }
        println("total: ${classes.size} classes")
    }
}

// -----------------------------------------------------------------------------
// 地域の最初のデータ（地域の設計の「最初のデータの作り方」）
//   ./gradlew generateRegionMigration                      → /.local/masterdata/ の郵便番号のデータから作る
//   ./gradlew generateRegionMigration -PpostalCodeCsv=<CSV> → CSV の置き場所を指定する
//   郵便番号のデータは Git に入れない。作ったマイグレーションは Git に入れる
// -----------------------------------------------------------------------------
tasks.register<JavaExec>("generateRegionMigration") {
    description = "郵便番号のデータから、地域の最初のデータのマイグレーションを作る"
    group = "region"
    classpath = sourceSets["tools"].runtimeClasspath
    mainClass.set("com.ecsite.tools.region.RegionMigrationGenerator")
    val csv = providers.gradleProperty("postalCodeCsv")
        .orElse(layout.projectDirectory.file("../../.local/masterdata/utf_ken_all/utf_ken_all.csv").asFile.path)
    args(
        csv.get(),
        layout.projectDirectory.file("src/tools/resources/region/postal-codes.txt").asFile.path,
        layout.projectDirectory.file("src/main/resources/db/migration/V202610200910__region_seed_master.sql").asFile.path,
    )
}

// -----------------------------------------------------------------------------
// Checkstyle（Javadoc の書き漏れ：コメントの書き方の「Java」、import：バックエンドの書き方の「書式」、使わない注釈：「null の扱い」）
//   全てのソースセット（main、test、integrationTest、testFixtures、tools、errorprone）の Java のファイルで、次を確認する。
//   ・import：使われていないもの（UnusedImports）、* の import（AvoidStarImport）、並び（CustomImportOrder）
//   ・Javadoc の書き漏れ（クラスとメンバー。private を含む。@param・@return は見ない）は main だけ。
//     test などは config/checkstyle/suppressions.xml で抑える。上書き（@Override）も見ない。
//   ・使わない注釈：JSpecify 以外の Nullable。import と完全修飾名の注釈を見る
//   生成したコード（jOOQ、OpenAPI。build/ の下）は見ない。ほかの規則は入れない。
//   規則：config/checkstyle/checkstyle.xml、報告：build/reports/checkstyle/
//   Checkstyle はビルドのツールで、アプリと依存のライセンスの検査の構成には入らない
// -----------------------------------------------------------------------------
checkstyle {
    toolVersion = libs.versions.checkstyle.get()
    isIgnoreFailures = false
    maxWarnings = 0
}

// 生成したコードは main の java.srcDirs に入っているので、手で書いたコードの置き場所（src/<ソースセット>/java）だけを渡す
tasks.withType<Checkstyle>().configureEach {
    val sourceSetName = name.removePrefix("checkstyle").replaceFirstChar { it.lowercase() }
    setSource(fileTree("src/$sourceSetName/java"))
}

// -----------------------------------------------------------------------------
// 重複の検出（PMD の CPD）。規則はバックエンドのテストの書き方の「テストのコードの重複」。
//   テストのソースセット（src/test、src/integrationTest、src/testFixtures）の Java のコードで、100 トークン以上の重複を見つけると失敗する。
//   直さない重複は、重複の場所を // CPD-OFF 理由 と // CPD-ON で囲む。main は見ない（生成したコードを含むため）。
//   報告：build/reports/cpd/。CPD の部品（cpd の構成。Java の部品だけにしている）は、pitest と同じく licenseReport の対象に入れて checkLicense で照合する（Gradle のプラグインは policy.json の gradlePlugins）
// -----------------------------------------------------------------------------
cpd {
    toolVersion = libs.versions.pmd.get()
    minimumTokenCount = 100
    language = "java"
    // 既定は実行する機械の文字コード。日本語を含むソースを読み違えて、読めないファイルが黙って飛ばされるのを防ぐ
    encoding = "UTF-8"
    isIgnoreFailures = false
}

tasks.cpdCheck {
    setSource(files("src/test/java", "src/integrationTest/java", "src/testFixtures/java"))
    include("**/*.java")
}

// -----------------------------------------------------------------------------
// mutation testing（PIT。カバレッジとは別に、テストが振る舞いを確認しているかを測る）
//   ./gradlew pitest で、domain のクラスに小さな変異を入れ、単体テストが失敗するか（変異を検出するか）を見る。
//   報告：build/reports/pitest/（html、xml。タイムスタンプのディレクトリを作らず、CI が決まったパスで読む）
//   単体テスト（src/test）だけを使う（統合テストは Docker が必要で、domain のテストもない）。
//   テストは targetTests で src/test の全ての単体テスト（com.ecsite.*）を渡す。省くと targetClasses（domain）と同じ範囲になり、
//   domain のクラスと同じパッケージのテストしか使われず、ほかのパッケージ（architecture、contract など）のテストが変異を検出できない。
//   PIT は変異の前にカバレッジを取るため、渡した全ての単体テストを 1 回実行する（CI で約 1 分）。変異ごとには、対象のクラスを実行するテストだけを実行する。
//   PIT は遅いので、check には入れない（CI は専用の手順で流す）。
//   PIT の本体と間接の依存は、pitest の構成を licenseReport の対象に入れて checkLicense で照合する（Gradle のプラグインは policy.json の gradlePlugins）
// -----------------------------------------------------------------------------
pitest {
    pitestVersion = libs.versions.pitest.engine.get()
    junit5PluginVersion = libs.versions.pitest.junit5.plugin.get()
    targetClasses = listOf("com.ecsite.module.*.domain.*")
    targetTests = listOf("com.ecsite.*")
    // テストの JVM の設定（systemProperty、ヒープ）を、test の task と同じ値にする。ないと、設定を読むテスト（ModuleDiagramTest など）が失敗し、PIT が失敗する。
    // test の task から読まないので、pitest は test に依存しない
    jvmArgs = unitTestSystemProperties.map { (key, value) -> "-D$key=$value" } + "-Xmx$unitTestMaxHeap" + javacExportArgs + javacOpenArgs
    // 4 コア（GitHub の ubuntu-latest）と手元で動く値
    threads = 4
    outputFormats = listOf("HTML", "XML")
    timestampedReports = false
    // mutation score（%）が下回ると失敗する。CI の値（97.16%。810 件中 787 件を検出）を整数に切り捨てて、さらに 1 下げた値
    mutationThreshold = 96
}

// jvmArgs で渡すファイルを、test の task と同じく inputs に宣言する（変わったときに PIT を再実行するため）
tasks.named("pitest") {
    declareUnitTestInputs()
}

// -----------------------------------------------------------------------------
// カバレッジ（テストの実行方法の「カバレッジと mutation score の基準の検査」）
//   単体と統合の実行データを合わせて 1 つの報告にする。生成したコード（jOOQ、OpenAPI）は数えない。
//   coverageReport：報告を作る。build/reports/jacoco/coverageReport/（html、xml）
//   coverageVerification：全体の行と分岐の割合が基準を下回ると失敗する。CI が報告を保存した後に流す
//   CI はテストをジョブに分けて流すので、他のジョブの実行データとクラスを渡す（テストもコンパイルも流さない）：
//   ./gradlew coverageReport -PcoverageExecDir=<*.exec を探すディレクトリ> -PcoverageClassesDir=<build/classes/java/main の写し>
//   各ジョブは別々にコンパイルするが、javac の出力は同じ入力なら同じなので、JaCoCo のクラスの ID は一致する
// -----------------------------------------------------------------------------
jacoco {
    toolVersion = libs.versions.jacoco.get()
}

/** 生成したコード（jOOQ、OpenAPI）は数えない */
val coverageExcludes = listOf("com/ecsite/jooq/**", "com/ecsite/api/**")

/** 報告と基準の検査が読む、実行データとクラス。-PcoverageExecDir と -PcoverageClassesDir があれば、そちらを使う */
fun JacocoReportBase.useCoverageInputs() {
    val execDir = providers.gradleProperty("coverageExecDir").orNull
    val classesDir = providers.gradleProperty("coverageClassesDir").orNull
    if (execDir != null) {
        // 渡された実行データを使う。テストの task には依存しない
        executionData.from(fileTree(execDir) { include("**/*.exec") })
    } else {
        executionData.from(
            tasks.test.map { it.extensions.getByType<JacocoTaskExtension>().destinationFile!! },
            integrationTest.map { it.extensions.getByType<JacocoTaskExtension>().destinationFile!! },
        )
    }
    if (classesDir != null) {
        // 渡されたクラスを使う。compileJava には依存しない
        sourceDirectories.from(layout.projectDirectory.dir("src/main/java"))
        classDirectories.setFrom(fileTree(classesDir) { exclude(coverageExcludes) })
    } else {
        sourceSets(sourceSets.main.get())
        classDirectories.setFrom(sourceSets.main.get().output.classesDirs.asFileTree.matching {
            exclude(coverageExcludes)
        })
    }
}

val coverageReport = tasks.register<JacocoReport>("coverageReport") {
    description = "単体と統合のテストを合わせたカバレッジの報告を作る"
    group = "verification"
    useCoverageInputs()
    reports {
        xml.required = true
        html.required = true
    }
}

tasks.check { finalizedBy(coverageReport) }

// 基準は、CI の値（行 99.45%、分岐 94.22%）を整数に切り捨てて、さらに 1 下げた値。書き方の変更（引数の null の検査など）で少し下がっても止めないため
tasks.register<JacocoCoverageVerification>("coverageVerification") {
    description = "単体と統合のテストを合わせたカバレッジが、基準を下回らないことを確認する"
    group = "verification"
    useCoverageInputs()
    violationRules {
        rule {
            limit {
                counter = "LINE"
                minimum = "0.98".toBigDecimal()
            }
            limit {
                counter = "BRANCH"
                minimum = "0.93".toBigDecimal()
            }
        }
    }
}

// -----------------------------------------------------------------------------
// 依存のライセンスの検査（依存とライセンス）
//   方針の正本は scripts/ci/licenses/policy.json（フロントの検査と共通）。
//   依存が書くライセンスの名前を policy の normalize で SPDX の識別子にそろえ、許可の一覧と、
//   条件付きの一覧（部品ごと）に合わない部品があれば checkLicense が失敗する。
//   どれか 1 つのライセンスが通れば通る（複数のライセンスから選べる部品のため）。
//   報告：build/reports/dependency-license/
// -----------------------------------------------------------------------------
val licensePolicyFile = rootProject.layout.projectDirectory.file("../../scripts/ci/licenses/policy.json").asFile

@Suppress("UNCHECKED_CAST")
val licensePolicy = groovy.json.JsonSlurper().parse(licensePolicyFile) as Map<String, Any>

/** 方針の部品の名前の形（maven:group:name、* は任意の文字列）→ checkLicense の正規表現（group:name） */
fun componentPattern(key: String): String =
    key.removePrefix("maven:").split("*").joinToString(".*") { Regex.escape(it) }

/** policy の normalize を、LicenseBundleNormalizer の bundle（名前の完全一致 → SPDX の識別子）にする */
fun licenseNormalizerBundle(): String {
    @Suppress("UNCHECKED_CAST")
    val normalize = (licensePolicy["normalize"] as Map<String, String>).filterKeys { it != "\$comment" }
    val ids = normalize.values.toSortedSet()
    return groovy.json.JsonOutput.toJson(
        mapOf(
            "bundles" to ids.map { mapOf("bundleName" to it, "licenseName" to it) },
            "transformationRules" to normalize.map { (name, id) ->
                mapOf("bundleName" to id, "licenseNamePattern" to Regex.escape(name))
            },
        )
    )
}

/** policy の許可と条件付きの一覧を、checkLicense の許可の一覧（allowedLicensesFile）にする */
fun allowedLicenses(): String {
    @Suppress("UNCHECKED_CAST")
    val allowed = licensePolicy["allowed"] as List<String>
    @Suppress("UNCHECKED_CAST")
    val conditional = licensePolicy["conditional"] as Map<String, Any>
    @Suppress("UNCHECKED_CAST")
    val conditionalLicenses = conditional["licenses"] as List<String>
    @Suppress("UNCHECKED_CAST")
    val components = (conditional["components"] as Map<String, String>).keys.filter { it.startsWith("maven:") }
    val entries = allowed.map { mapOf("moduleLicense" to Regex.escape(it), "moduleName" to ".*") } +
        components.flatMap { component ->
            conditionalLicenses.map { mapOf("moduleLicense" to Regex.escape(it), "moduleName" to componentPattern(component)) }
        }
    return groovy.json.JsonOutput.toJson(mapOf("allowedLicenses" to entries))
}

/**
 * POM にライセンスの名前があれば、POM だけを使う（MANIFEST と、jar の中のライセンスのファイルを捨てる）。
 * jar のライセンスのファイルは、同梱した他の部品のライセンスの文も含むことがあり（mysql-connector-j の
 * GPL の LICENSE の中の Apache-2.0 など）、それで通ってしまうのを防ぐ。POM に名前がなければ、他から読む。
 */
class PreferPomLicenses : com.github.jk1.license.filter.DependencyFilter {
    override fun filter(source: com.github.jk1.license.ProjectData): com.github.jk1.license.ProjectData {
        source.configurations.flatMap { it.dependencies }.forEach { module ->
            if (module.poms.any { pom -> pom.licenses.any { !it.name.isNullOrBlank() } }) {
                module.manifests.clear()
                module.licenseFiles.clear()
            }
        }
        return source
    }
}

val allowedLicensesOutput = layout.buildDirectory.file("license-policy/allowed-licenses.json")

licenseReport {
    // 実行時、コンパイル時、テスト、注釈の処理、jOOQ のコード生成。
    // Error Prone の errorprone 構成は解決できないが、annotationProcessor が継承するので、そこで検査に入る
    // buildscript の classpath（生成で使う Testcontainers・Flyway）は構成に出ないが、同じ部品が統合テストと実行時の構成に入る
    configurations = arrayOf(
        "compileClasspath", "runtimeClasspath",
        "testCompileClasspath", "testRuntimeClasspath",
        "integrationTestCompileClasspath", "integrationTestRuntimeClasspath",
        "testFixturesCompileClasspath", "testFixturesRuntimeClasspath",
        "errorproneCompileClasspath",
        "annotationProcessor", "jooqGenerator",
        "pitest", "cpd",
    )
    filters = arrayOf(
        PreferPomLicenses(),
        com.github.jk1.license.filter.LicenseBundleNormalizer(licenseNormalizerBundle().byteInputStream(), false),
    )
    renderers = arrayOf(com.github.jk1.license.render.JsonReportRenderer("licenses.json", false))
    allowedLicensesFile = allowedLicensesOutput.get().asFile
}

val licensePolicyTask = tasks.register("licensePolicy") {
    description = "policy.json から checkLicense の許可の一覧を作る"
    group = "verification"
    inputs.file(licensePolicyFile)
    outputs.file(allowedLicensesOutput)
    doLast {
        allowedLicensesOutput.get().asFile.writeText(allowedLicenses())
    }
}

tasks.named("checkLicense") {
    dependsOn(licensePolicyTask)
    // 依存の名前の正規化は設定のときに読むので、方針が変わったら報告も再作成する
    inputs.file(licensePolicyFile)
}
tasks.named("generateLicenseReport") { inputs.file(licensePolicyFile) }

tasks.check { dependsOn("checkLicense") }

// -----------------------------------------------------------------------------
// jOOQ コード生成
//   スキーマの正本は Flyway のマイグレーション（バックエンドのアーキテクチャの「Flyway」）。
//   生成時に Testcontainers で使い捨ての PostgreSQL を起動し、マイグレーションを適用してから生成する。
//   → compose の DB を起動していなくてもビルドできる（Docker は必要）
//   生成コードはコミットしない（build/ 配下）。
// -----------------------------------------------------------------------------
val migrationDir = layout.projectDirectory.dir("src/main/resources/db/migration")

// 生成の対象にする schema の一覧（jooqSchemas）は、単体テストの system property でも使うので、上の単体テストの設定の前で定義する

jooq {
    version.set(libs.versions.jooq.get())

    configurations {
        create("main") {
            jooqConfiguration.apply {
                logging = Logging.WARN

                // 接続情報 ※url / user / password は generateJooq 実行時にコンテナのものへ差し替える
                jdbc.apply {
                    driver = "org.postgresql.Driver"
                }

                generator.apply {
                    name = "org.jooq.codegen.JavaGenerator"

                    database.apply {
                        name = "org.jooq.meta.postgres.PostgresDatabase"
                        schemata.addAll(jooqSchemas.map { SchemaMappingType().withInputSchema(it) })
                        // 楽観ロック用カラム
                        recordVersionFields = "version"
                        // 型の強制変換：timestamptz → Instant
                        forcedTypes.add(ForcedType().apply {
                            name = "INSTANT"
                            includeTypes = "(?i)timestamptz|timestamp\\ with\\ time\\ zone"
                        })
                    }

                    generate.apply {
                        isFluentSetters = true
                        isJavaTimeTypes = true
                    }

                    target.apply {
                        packageName = "com.ecsite.jooq"
                    }
                }
            }
        }
    }
}

tasks.named<JooqGenerate>("generateJooq") {
    // 入力（マイグレーションと生成の設定）が変わらなければ省く。プラグインの既定は毎回生成し直す（約 6 秒）。
    // 接続先はコンテナを起動した後に差し替えるので、入力の比較には入らない
    allInputsDeclared.set(true)
    // マイグレーションが変わったら再生成する
    inputs.dir(migrationDir)

    // 使い捨て PostgreSQL（docker/compose.yaml と同じイメージ）
    val container = PostgreSQLContainer(DockerImageName.parse(composeImage("postgres")))

    // jooq { } ブロックで組んだ Configuration と同一インスタンスを参照している
    val jdbc = jooq.configurations.getByName("main").jooqConfiguration.jdbc
    val migrationLocation = "filesystem:${migrationDir.asFile.absolutePath}"

    doFirst {
        container.start()
        Flyway.configure()
            .dataSource(container.jdbcUrl, container.username, container.password)
            .locations(migrationLocation)
            .load()
            .migrate()
        jdbc.url = container.jdbcUrl
        jdbc.user = container.username
        jdbc.password = container.password
    }
    doLast {
        container.stop()
    }
}

// -----------------------------------------------------------------------------
// OpenAPI からのコード生成
//   API 契約の正本はリポジトリのルートの api/openapi/（API の規約）。
//   Controller が実装するインターフェースとモデルを生成する。生成コードはコミットしない（build/ 配下）。
// -----------------------------------------------------------------------------
// 生成する API：名前 → パッケージ（com.ecsite.api.<名前>）
val openApiSpecs = listOf("admin", "store")

val openApiGenerateTasks = openApiSpecs.map { spec ->
    tasks.register<org.openapitools.generator.gradle.plugin.tasks.GenerateTask>("openApiGenerate${spec.replaceFirstChar { it.uppercase() }}") {
        description = "api/openapi/$spec.yaml から Spring のインターフェースとモデルを生成する"
        group = "openapi"
        generatorName.set("spring")
        inputSpec.set(openApiDir.file("$spec.yaml").asFile.absolutePath)
        outputDir.set(layout.buildDirectory.dir("generated/openapi/$spec").get().asFile.absolutePath)
        apiPackage.set("com.ecsite.api.$spec")
        modelPackage.set("com.ecsite.api.$spec.model")
        // 生成するのはソースだけ（README、pom など不要）
        globalProperties.set(mapOf("apis" to "", "models" to "", "supportingFiles" to "ApiUtil.java"))
        configOptions.set(
            mapOf(
                // Controller が実装するインターフェースだけを生成する
                "interfaceOnly" to "true",
                // 未実装のメソッドがコンパイルエラーになるよう、既定の実装（501）を作らない
                "skipDefaultInterface" to "true",
                "useSpringBoot4" to "true",
                "useJackson3" to "true",
                // tag ごとにインターフェースを分ける
                "useTags" to "true",
                // 入力検証は Bean Validation で行う（API の規約）
                "useBeanValidation" to "true",
                // 一覧の要素の null は 400 で拒否する。要素の null を許す一覧は、契約で items に nullable: true と書く
                "additionalItemsAnnotations" to "@NotNull",
                // Swagger のアノテーションは付けない
                "documentationProvider" to "none",
                "annotationLibrary" to "none",
                "hideGenerationTimestamp" to "true",
                // JSON の出力・null の扱いはアプリ全体の設定に任せる（項目ごとのアノテーションは付けない）
                "generateJsonIncludeAnnotations" to "false",
                "generateJsonSetterNullsAnnotations" to "false",
                // nullable の項目は JsonNullable で表す（既定）。jackson-databind-nullable は Jackson 3 に対応済み
                "openApiNullable" to "true",
            )
        )
        // 契約が変わったら再生成する
        inputs.dir(openApiDir)
    }
}

sourceSets.main {
    java.srcDirs(openApiSpecs.map { layout.buildDirectory.dir("generated/openapi/$it/src/main/java") })
}

tasks.named("compileJava") { dependsOn(openApiGenerateTasks) }

// 管理 API の権限の判定は、起動時に admin.yaml の x-required-permission を読む。
// 店舗 API の token の要否は、起動時に store.yaml の security を読む。
// 生成と同じファイルをリソースに写す（classpath:openapi/admin.yaml、classpath:openapi/store.yaml）
tasks.processResources {
    from(openApiDir) {
        include("admin.yaml", "store.yaml")
        into("openapi")
    }
}

// OpenAPI の構文の検証。check に含めるので、ローカルと CI で同じ検証が走る
val openApiValidateTasks = openApiSpecs.map { spec ->
    tasks.register<org.openapitools.generator.gradle.plugin.tasks.ValidateTask>("openApiValidate${spec.replaceFirstChar { it.uppercase() }}") {
        description = "api/openapi/$spec.yaml の構文を検証する"
        group = "openapi"
        inputSpec.set(openApiDir.file("$spec.yaml").asFile.absolutePath)
        // 推奨事項（ルールの違反ではないもの）でも失敗させる
        recommend.set(true)
    }
}

tasks.check { dependsOn(openApiValidateTasks) }

// -----------------------------------------------------------------------------
// 本番の jar の中身
// -----------------------------------------------------------------------------
// ローカル・E2E・Stripe の sandbox の設定は、mock のフラグとローカル用の秘密情報を持つので、本番の jar に入れない。
// bootRun とテストは、今どおりリソースから読む
val localOnlyResources = listOf("application-local.yml", "application-e2e.yml", "application-stripe.yml")

tasks.bootJar {
    exclude(localOnlyResources)
}

val checkBootJar = tasks.register("checkBootJar") {
    description = "本番の jar に、ローカル・E2E・Stripe の sandbox の設定ファイルがないことを確認する"
    group = "verification"
    val jar = tasks.bootJar.flatMap { it.archiveFile }
    inputs.file(jar)
    doLast {
        val names = ZipFile(jar.get().asFile).use { zip -> zip.entries().asSequence().map { it.name }.toList() }
        val found = names.filter { name -> localOnlyResources.any { name.endsWith("/$it") } }
        if (found.isNotEmpty()) {
            throw GradleException("本番の jar に入れない設定ファイルがある：$found")
        }
    }
}

tasks.check { dependsOn(checkBootJar) }

// -----------------------------------------------------------------------------
// テストのクラスの名前の重なり
// -----------------------------------------------------------------------------
// 単体テスト・統合テスト・テスト用の共通コードの間で、同じパッケージに同じ名前のクラスを置くと、
// クラスパスで片方が隠れ、テストが流れないか、別のクラスを読む
val testSourceSetNames = listOf("test", "integrationTest", "testFixtures")

/** テストのソースセットのコンパイルの task の名前（compileTestJava など）。コンパイルオプションで使う */
val testCompileTaskNames = testSourceSetNames.map { "compile${it.replaceFirstChar { c -> c.uppercase() }}Java" }

val checkTestClassNames = tasks.register("checkTestClassNames") {
    description = "テストのソースセットの間に、同じ完全修飾名のクラスがないことを確認する"
    group = "verification"
    val roots = testSourceSetNames.associateWith { name -> layout.projectDirectory.dir("src/$name/java") }
    roots.values.forEach { root -> inputs.dir(root).optional() }
    doLast {
        val owners = mutableMapOf<String, MutableList<String>>()
        roots.forEach { (name, root) ->
            val dir = root.asFile
            if (!dir.isDirectory) return@forEach
            dir.walkTopDown().filter { it.isFile && it.extension == "java" }.forEach { file ->
                val fqn = file.relativeTo(dir).invariantSeparatorsPath.removeSuffix(".java").replace('/', '.')
                owners.getOrPut(fqn) { mutableListOf() }.add(name)
            }
        }
        val duplicated = owners.filterValues { it.size > 1 }
        if (duplicated.isNotEmpty()) {
            throw GradleException("同じ完全修飾名のテストのクラスがある：" +
                    duplicated.entries.joinToString { (fqn, sets) -> "$fqn（${sets.joinToString("、")}）" })
        }
    }
}

tasks.check { dependsOn(checkTestClassNames) }

// -----------------------------------------------------------------------------
// コンパイルオプション（Error Prone と NullAway を含む）
// -----------------------------------------------------------------------------
tasks.withType<JavaCompile>().configureEach {
    // リフレクション用にメソッド引数名を保持
    options.compilerArgs.add("-parameters")
    options.encoding = "UTF-8"
    // 警告も失敗にする（Error Prone の警告も、javac の -Werror で失敗になる）
    options.compilerArgs.add("-Werror")
    // 独自の検査の本体（src/errorprone）：javac の内部の API を使うので、パッケージを export する。Error Prone は動かさない
    //   （errorprone の構成が自分の出力を含むので、動かすと自分のコンパイルに自分が必要になる循環になる）
    if (name == "compileErrorproneJava") {
        options.compilerArgs.addAll(javacExportArgs)
        options.errorprone.enabled.set(false)
    }
    options.errorprone {
        // 生成したコード（jOOQ、OpenAPI。build/generated の下）は検査しない
        excludedPaths.set(".*[/\\\\]build[/\\\\]generated.*")
        disableWarningsInGeneratedCode.set(true)
        // Lombok の @NonNull の引数を持つクラスで Error Prone が例外を投げ、コンパイルが失敗するので無効にする
        disable("StringConcatToTextBlock")
        // enum のフィールドは List.of で作る一覧で、Error Prone は List の型を変更できると判断する。
        // 誤った報告を消すための注釈（@Immutable、@SuppressWarnings）しか生まないので無効にする
        disable("ImmutableEnumChecker")
        // テストのソースセットだけ、次の 2 つを無効にする。テストの record の配列の成分（検証の確認のため）と、
        // テストのツール（JsonPath.read と同じ形の read）で、本番の誤りにつながらない
        if (name in testCompileTaskNames) {
            disable("ArrayRecordComponent", "TypeParameterUnusedInFormals")
        }
        // 独自の検査 EntityEqualityAssertion は、テストのソースセットのコンパイルだけで動かし、エラーにする（main と tools では動かさない）
        if (name in testCompileTaskNames) {
            check("EntityEqualityAssertion", CheckSeverity.ERROR)
        } else {
            disable("EntityEqualityAssertion")
        }
        // NullAway は main のコンパイルだけ動かし、報告はエラーにする。
        // 注釈のない引数・戻り値・フィールドは null でないとみなし、null を取りうる所は JSpecify の @Nullable で示す
        // （バックエンドの書き方の「静的解析」）。
        if (name == "compileJava") {
            check("NullAway", CheckSeverity.ERROR)
            // com.ecsite.jooq（jOOQ の生成）と com.ecsite.api（OpenAPI の生成）は、注釈のない生成コードとして扱う
            option("NullAway:AnnotatedPackages", "com.ecsite")
            option("NullAway:UnannotatedSubPackages", "com.ecsite.jooq,com.ecsite.api")
            option("NullAway:CustomContractAnnotations", "org.springframework.lang.Contract")
            // 注釈のないパッケージ（上の生成コードなど）でも、明示した @Nullable を読む。次を見つける：
            // 生成した interface の @Nullable の引数を、実装側が注釈なしで上書きした所と、
            // 生成したモデルの @Nullable の getter の値を、null でないとみなす引数に渡す所
            option("NullAway:AcknowledgeRestrictiveAnnotations", "true")
            // ジェネリクスの型引数と配列の要素の null も検査する（JSpecify mode。JDK 22 以上が必要）
            option("NullAway:JSpecifyMode", "true")
        } else {
            // test、integrationTest、testFixtures、tools、errorprone は検査しない。テストは検証の失敗を確認するため、
            // 意図して null を渡す
            disable("NullAway")
        }
    }
}
