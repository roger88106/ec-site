package com.ecsite.module.catalog.infrastructure.persistence;

import com.ecsite.common.model.id.ProductId;
import com.ecsite.common.model.id.TaxCategoryId;
import com.ecsite.module.catalog.domain.product.Product;
import com.ecsite.module.catalog.domain.product.ProductFactory;
import com.ecsite.module.catalog.domain.product.port.ProductRepository;
import com.ecsite.module.catalog.domain.product.vo.PriceExclTax;
import com.ecsite.module.catalog.domain.product.vo.ProductCode;
import com.ecsite.module.catalog.domain.product.vo.PublicationPeriod;
import com.ecsite.module.catalog.domain.product.vo.PublicationStatus;
import com.ecsite.support.config.IntegrationTest;
import org.jooq.DSLContext;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Stream;

import static com.ecsite.jooq.catalog.Tables.PRODUCT;
import static org.assertj.core.api.Assertions.assertThat;

/**
 * C 側に表示される条件の統合テスト
 *
 * <p>条件は SQL（{@link ProductVisibility}）の 1 か所にある。
 * そこで、公開状態と公開期間の全ての組み合わせで、期待する結果を直接書いて確認する。テストごとにロールバックする。
 */
@IntegrationTest
@Transactional
class ProductVisibilityTest {

    // ============================== 定数 ==============================

    /**
     * テストの現在時刻
     *
     * <p>日本時間の 2026-10-08 00:00。
     */
    private static final Instant NOW = Instant.parse("2026-10-07T15:00:00Z");

    /**
     * 1 日
     */
    private static final Duration ONE_DAY = Duration.ofDays(1);

    /**
     * 1 マイクロ秒
     *
     * <p>DB が持つ時刻の最小の単位。公開期間の境界から最小の単位だけずらした時刻を作るのに使う。
     */
    private static final Duration ONE_MICROSECOND = Duration.of(1, ChronoUnit.MICROS);

    /**
     * 現在より過去の時刻
     */
    private static final Instant PAST = NOW.minus(ONE_DAY);

    /**
     * 現在より未来の時刻
     */
    private static final Instant FUTURE = NOW.plus(ONE_DAY);

    // ============================== Bean ==============================

    @Autowired
    ProductRepository repository;

    @Autowired
    ProductFactory factory;

    @Autowired
    DSLContext dsl;

    // ============================== テスト ==============================

    @Nested
    @DisplayName("表示条件の組み合わせ")
    class VisibilityCombinations {

        @ParameterizedTest(name = "「{0}」")
        @MethodSource("cases")
        @DisplayName("BR-2 公開中で公開期間内の商品だけが表示される")
        void visibleOnlyWhenPublishedWithinPeriod(String name, PublicationStatus status, Instant start, Instant end,
                                                  boolean expectedVisible) {
            // 準備：公開状態と公開期間を指定した商品を保存する
            var product = restored(1, status, PublicationPeriod.of(start, end));
            repository.add(product);

            // 操作と確認：SQL の条件で表示されるかが、期待どおりである
            assertThat(visibleIds(product.id().value())).hasSize(expectedVisible ? 1 : 0);
        }

        /**
         * 公開状態と公開期間の組み合わせと、期待する表示の結果
         *
         * <p>公開状態は 3 つ、開始と終了はそれぞれ なし・過去・現在ちょうど・未来。開始が終了以後の組み合わせは除く。
         *
         * @return 場合の名前、公開状態、開始、終了、表示されるか
         */
        static Stream<Arguments> cases() {
            return Stream.of(
                    row(PublicationStatus.UNPUBLISHED, null, null, false),
                    row(PublicationStatus.UNPUBLISHED, null, PAST, false),
                    row(PublicationStatus.UNPUBLISHED, null, NOW, false),
                    row(PublicationStatus.UNPUBLISHED, null, FUTURE, false),
                    row(PublicationStatus.UNPUBLISHED, PAST, null, false),
                    row(PublicationStatus.UNPUBLISHED, PAST, NOW, false),
                    row(PublicationStatus.UNPUBLISHED, PAST, FUTURE, false),
                    row(PublicationStatus.UNPUBLISHED, NOW, null, false),
                    row(PublicationStatus.UNPUBLISHED, NOW, FUTURE, false),
                    row(PublicationStatus.UNPUBLISHED, FUTURE, null, false),
                    row(PublicationStatus.PUBLISHED, null, null, true),
                    row(PublicationStatus.PUBLISHED, null, PAST, false),
                    row(PublicationStatus.PUBLISHED, null, NOW, false),
                    row(PublicationStatus.PUBLISHED, null, FUTURE, true),
                    row(PublicationStatus.PUBLISHED, PAST, null, true),
                    row(PublicationStatus.PUBLISHED, PAST, NOW, false),
                    row(PublicationStatus.PUBLISHED, PAST, FUTURE, true),
                    row(PublicationStatus.PUBLISHED, NOW, null, true),
                    row(PublicationStatus.PUBLISHED, NOW, FUTURE, true),
                    row(PublicationStatus.PUBLISHED, FUTURE, null, false),
                    row(PublicationStatus.DISCONTINUED, null, null, false),
                    row(PublicationStatus.DISCONTINUED, null, PAST, false),
                    row(PublicationStatus.DISCONTINUED, null, NOW, false),
                    row(PublicationStatus.DISCONTINUED, null, FUTURE, false),
                    row(PublicationStatus.DISCONTINUED, PAST, null, false),
                    row(PublicationStatus.DISCONTINUED, PAST, NOW, false),
                    row(PublicationStatus.DISCONTINUED, PAST, FUTURE, false),
                    row(PublicationStatus.DISCONTINUED, NOW, null, false),
                    row(PublicationStatus.DISCONTINUED, NOW, FUTURE, false),
                    row(PublicationStatus.DISCONTINUED, FUTURE, null, false)
            );
        }

        /**
         * 場合の名前と引数の組を作る。
         *
         * @param status          公開状態
         * @param start           公開開始日時
         * @param end             公開終了日時
         * @param expectedVisible 表示されるか
         * @return 引数の組
         */
        private static Arguments row(PublicationStatus status, Instant start, Instant end, boolean expectedVisible) {
            var statusLabel = switch (status) {
                case UNPUBLISHED -> "非公開";
                case PUBLISHED -> "公開";
                case DISCONTINUED -> "販売終了";
            };
            return Arguments.of(statusLabel + "、開始" + label(start) + "、終了" + label(end) + "："
                    + (expectedVisible ? "表示する" : "表示しない"), status, start, end, expectedVisible);
        }

        /**
         * 時刻の呼び名を返す。
         *
         * @param instant 時刻
         * @return 呼び名
         */
        private static String label(Instant instant) {
            if (instant == null) {
                return "なし";
            }
            if (instant.equals(PAST)) {
                return "過去";
            }
            return instant.equals(NOW) ? "現在ちょうど" : "未来";
        }
    }

    @Nested
    @DisplayName("公開期間の境界")
    class Boundaries {

        @Test
        @DisplayName("BR-2 公開開始日時ちょうどから表示される")
        void visibleFromPublishStart() {
            // 準備：公開開始日時が現在ちょうどの、公開中の商品
            var startsNow = restored(1, PublicationStatus.PUBLISHED, PublicationPeriod.of(NOW, null));
            repository.add(startsNow);

            // 操作と確認：SQL の条件で表示される
            assertThat(visibleIds(startsNow.id().value())).containsExactly(startsNow.id().value());
        }

        @Test
        @DisplayName("BR-2 公開終了日時ちょうどで表示されなくなる")
        void invisibleFromPublishEnd() {
            // 準備：公開終了日時が現在ちょうどの、公開中の商品
            var endsNow = restored(2, PublicationStatus.PUBLISHED, PublicationPeriod.of(null, NOW));
            repository.add(endsNow);

            // 操作と確認：SQL の条件で表示されない
            assertThat(visibleIds(endsNow.id().value())).isEmpty();
        }

        @Test
        @DisplayName("BR-2 公開開始日時が現在の 1 マイクロ秒後なら表示されない")
        void invisibleJustBeforePublishStart() {
            // 準備：公開開始日時が現在の 1 マイクロ秒後の、公開中の商品
            var startsJustAfterNow = restored(3, PublicationStatus.PUBLISHED,
                    PublicationPeriod.of(NOW.plus(ONE_MICROSECOND), null));
            repository.add(startsJustAfterNow);

            // 操作と確認：SQL の条件で表示されない
            assertThat(visibleIds(startsJustAfterNow.id().value())).isEmpty();
        }

        @Test
        @DisplayName("BR-2 公開終了日時が現在の 1 マイクロ秒後なら表示される")
        void visibleJustBeforePublishEnd() {
            // 準備：公開終了日時が現在の 1 マイクロ秒後の、公開中の商品
            var endsJustAfterNow = restored(4, PublicationStatus.PUBLISHED,
                    PublicationPeriod.of(null, NOW.plus(ONE_MICROSECOND)));
            repository.add(endsJustAfterNow);

            // 操作と確認：SQL の条件で表示される
            assertThat(visibleIds(endsJustAfterNow.id().value())).containsExactly(endsJustAfterNow.id().value());
        }
    }

    // ============================== 操作の補助 ==============================

    /**
     * SQL の条件で、指定した商品が現在時刻に表示されるなら、その ID を返す。
     *
     * @param productId 商品 ID
     * @return 表示されるなら商品 ID の 1 件、表示されないなら空
     */
    private List<UUID> visibleIds(UUID productId) {
        return dsl.select(PRODUCT.ID).from(PRODUCT)
                .where(PRODUCT.ID.eq(productId))
                .and(ProductVisibility.visibleAt(NOW))
                .fetch(PRODUCT.ID);
    }

    // ============================== 準備の補助 ==============================

    /**
     * 状態と公開期間を指定した商品を作る（保存はしない）。
     *
     * <p>バリアントなしで状態を決めるため、スナップショットから作る。公開中の商品は、初めて表示した日時を持たせる（公開中の商品として成り立たせるため）。
     *
     * @param sequence 品番と商品名に付ける連番
     * @param status   公開状態
     * @param period   公開期間
     * @return 商品
     */
    private Product restored(int sequence, PublicationStatus status, PublicationPeriod period) {
        var created = factory.create(new ProductId(UUID.randomUUID()), ProductCode.of("VIS-" + sequence), "商品 " + sequence, "",
                new TaxCategoryId(UUID.randomUUID()), PriceExclTax.of(1000), Set.of(), List.of());
        var snapshot = created.toSnapshot();
        return factory.restore(new Product.Snapshot(snapshot.id(), snapshot.productCode(), snapshot.name(),
                snapshot.description(), snapshot.taxCategoryId(), snapshot.priceExclTax(), snapshot.categoryIds(),
                snapshot.axes(), status, status == PublicationStatus.PUBLISHED ? NOW : null, period, snapshot.images(),
                snapshot.variants(), snapshot.version()));
    }
}
