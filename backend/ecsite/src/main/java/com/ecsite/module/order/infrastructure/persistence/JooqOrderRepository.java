package com.ecsite.module.order.infrastructure.persistence;

import com.ecsite.common.error.CommonErrorCode;
import com.ecsite.common.error.RestoreGuard;
import com.ecsite.common.error.exception.BusinessException;
import com.ecsite.common.model.base.DomainEvents;
import com.ecsite.common.model.id.MemberId;
import com.ecsite.common.model.id.OperatorId;
import com.ecsite.common.model.id.OrderId;
import com.ecsite.common.model.id.VariantId;
import com.ecsite.common.model.value.Money;
import com.ecsite.common.model.value.Operator;
import com.ecsite.common.persistence.AdvisoryLockSpace;
import com.ecsite.common.persistence.AdvisoryLocks;
import com.ecsite.jooq.ordering.tables.records.SalesOrderLineRecord;
import com.ecsite.jooq.ordering.tables.records.SalesOrderRecord;
import com.ecsite.jooq.ordering.tables.records.SalesOrderTaxRecord;
import com.ecsite.module.order.domain.checkout.CheckoutId;
import com.ecsite.module.order.domain.order.Order;
import com.ecsite.module.order.domain.order.OrderStatus;
import com.ecsite.module.order.domain.order.port.OrderRepository;
import com.ecsite.module.order.domain.order.vo.AddressArea;
import com.ecsite.module.order.domain.order.vo.BuyerProfile;
import com.ecsite.module.order.domain.order.vo.Cancellation;
import com.ecsite.module.order.domain.order.vo.CancellationKind;
import com.ecsite.module.order.domain.order.vo.CancellationRequest;
import com.ecsite.module.order.domain.order.vo.Gender;
import com.ecsite.module.order.domain.order.vo.OrderLine;
import com.ecsite.module.order.domain.order.vo.OrderNumber;
import com.ecsite.module.order.domain.order.vo.ShippingAddress;
import com.ecsite.module.order.domain.quote.Amounts;
import com.ecsite.module.order.domain.quote.AxisValue;
import com.ecsite.module.order.domain.quote.TaxAmount;
import lombok.RequiredArgsConstructor;
import org.jooq.DSLContext;
import org.jooq.Field;
import org.jooq.JSONB;
import org.jooq.Records;
import org.jooq.Result;
import org.jspecify.annotations.Nullable;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Repository;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

import java.math.BigDecimal;
import java.time.Clock;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static com.ecsite.jooq.ordering.Tables.SALES_ORDER;
import static com.ecsite.jooq.ordering.Tables.SALES_ORDER_LINE;
import static com.ecsite.jooq.ordering.Tables.SALES_ORDER_TAX;
import static org.jooq.impl.DSL.multiset;
import static org.jooq.impl.DSL.selectFrom;

/**
 * 注文のリポジトリ
 *
 * <p>注文、明細、税率ごとの消費税額を、集約の単位で保存・再構築する。
 */
@Repository
@RequiredArgsConstructor
class JooqOrderRepository implements OrderRepository {

    /**
     * 集約の名前
     *
     * <p>復元に失敗したときのメッセージに書く。
     */
    private static final String AGGREGATE_NAME = "order";

    /**
     * 軸の値の一覧の型（jsonb の読み書き）
     */
    private static final TypeReference<List<AxisValue>> AXIS_VALUES = new TypeReference<>() {
    };

    /**
     * jOOQ DSL Context
     */
    private final DSLContext dsl;

    /**
     * 軸の値の写しを jsonb にするための JSON の変換
     */
    private final JsonMapper jsonMapper;

    /**
     * イベントの発行
     */
    private final ApplicationEventPublisher eventPublisher;

    /**
     * 時計（作成・更新日時）
     */
    private final Clock clock;

// ============================== 取得列と変換 ==============================

    /**
     * 注文の行と一緒に読む、明細の行（行番号の順）
     */
    private static final Field<Result<SalesOrderLineRecord>> LINES_OF_ORDER = multiset(
            selectFrom(SALES_ORDER_LINE)
                    .where(SALES_ORDER_LINE.ORDER_ID.eq(SALES_ORDER.ID))
                    .orderBy(SALES_ORDER_LINE.LINE_NO));

    /**
     * 注文の行と一緒に読む、税率ごとの消費税額の行（税率の高い順）
     */
    private static final Field<Result<SalesOrderTaxRecord>> TAXES_OF_ORDER = multiset(
            selectFrom(SALES_ORDER_TAX)
                    .where(SALES_ORDER_TAX.ORDER_ID.eq(SALES_ORDER.ID))
                    .orderBy(SALES_ORDER_TAX.RATE_PERCENT.desc()));

// ============================== 保存処理 ==============================

    /**
     * 注文を保存する。
     *
     * <p>注文番号の一意制約に当たったら、何もせずに false を返す。
     *
     * @param order 注文
     * @return 保存したら true
     */
    @Override
    public boolean insert(Order order) {
        var snapshot = order.toSnapshot();
        var now = clock.instant();
        var record = dsl.newRecord(SALES_ORDER);
        writeState(record, snapshot);
        record.setId(snapshot.id().value());
        record.setOrderNumber(snapshot.orderNumber().value());
        record.setCheckoutId(snapshot.checkoutId().value());
        record.setMemberId(snapshot.memberId().value());
        record.setOrderedAt(snapshot.orderedAt());
        record.setItemsTotal(snapshot.amounts().itemsTotal().yen());
        record.setShippingFee(snapshot.amounts().shippingFee().yen());
        record.setTotalAmount(snapshot.amounts().total().yen());
        var shippingTax = snapshot.shippingTax();
        record.setShippingTax(shippingTax == null ? null : shippingTax.yen());
        record.setEmail(snapshot.email());

        var address = snapshot.shippingAddress();
        record.setRecipientName(address.name());
        record.setPostalCode(address.postalCode());
        record.setPrefectureCode(address.area().prefectureCode());
        record.setPrefectureName(address.area().prefectureName());
        record.setMunicipalityCode(address.area().municipalityCode());
        record.setMunicipalityName(address.area().municipalityName());
        record.setAddress(address.address());
        record.setPhone(address.phone());

        var buyer = snapshot.buyerProfile();
        record.setBuyerAge(buyer.age() == null ? null : buyer.age().shortValue());
        record.setBuyerGender(buyer.gender() == null ? null : buyer.gender().name());
        record.setVersion(snapshot.version());

        record.setCreatedAt(now);
        record.setUpdatedAt(now);

        // 注文番号の重複は、例外にせず（トランザクションを壊さず）挿入されなかったことで知る
        int inserted = dsl.insertInto(SALES_ORDER).set(record)
                .onConflict(SALES_ORDER.ORDER_NUMBER)
                .doNothing()
                .execute();
        if (inserted == 0) {
            return false;
        }
        insertLines(snapshot);
        DomainEvents.publish(eventPublisher, order);
        return true;
    }

    /**
     * 注文の状態の変更を保存する。
     *
     * <p>バージョンが読んだときと同じ場合に、注文の行だけを更新する。
     * 行ロックして読んだ注文を保存するので競合は起きないが、ロックを取らずに保存したときの安全網にする。
     *
     * @param order 変更した注文
     * @throws BusinessException 読み込んだ後に他で変更された（{@code CONCURRENT_MODIFICATION}）
     */
    @Override
    public void update(Order order) {
        // 明細と金額は成立の後に変わらない
        var snapshot = order.toSnapshot();
        var record = dsl.newRecord(SALES_ORDER);
        writeState(record, snapshot);
        record.setVersion(snapshot.version() + 1);
        record.setUpdatedAt(clock.instant());
        int updated = dsl.update(SALES_ORDER).set(record)
                .where(SALES_ORDER.ID.eq(snapshot.id().value()))
                .and(SALES_ORDER.VERSION.eq(snapshot.version()))
                .execute();
        if (updated == 0) {
            throw BusinessException.of(CommonErrorCode.CONCURRENT_MODIFICATION);
        }
        DomainEvents.publish(eventPublisher, order);
    }

// ============================== 検索処理 ==============================

    /**
     * 注文を行ロックして取得する。
     *
     * @param id 注文 ID
     * @return 注文
     */
    @Override
    public Optional<Order> lockById(OrderId id) {
        return dsl.selectFrom(SALES_ORDER)
                .where(SALES_ORDER.ID.eq(id.value()))
                .forUpdate()
                .fetchOptional()
                .map(this::restore);
    }

    /**
     * 注文を取得する。
     *
     * @param id 注文 ID
     * @return 注文
     */
    @Override
    public Optional<Order> findById(OrderId id) {
        return dsl.selectFrom(SALES_ORDER)
                .where(SALES_ORDER.ID.eq(id.value()))
                .fetchOptional()
                .map(this::restore);
    }

    /**
     * 注文手続きの注文 ID を取得する。
     *
     * @param checkoutId 注文手続き ID
     * @return 注文 ID
     */
    @Override
    public Optional<OrderId> findIdByCheckoutId(CheckoutId checkoutId) {
        return dsl.select(SALES_ORDER.ID)
                .from(SALES_ORDER)
                .where(SALES_ORDER.CHECKOUT_ID.eq(checkoutId.value()))
                .fetchOptional(SALES_ORDER.ID)
                .map(OrderId::new);
    }

    /**
     * 会員の支払待ちの注文の ID を、注文日時の新しい順に取得する。
     *
     * @param memberId 会員 ID
     * @return 注文 ID
     */
    @Override
    public List<OrderId> findPendingIdsByMemberId(MemberId memberId) {
        return dsl.select(SALES_ORDER.ID)
                .from(SALES_ORDER)
                .where(SALES_ORDER.MEMBER_ID.eq(memberId.value()), SALES_ORDER.STATUS.eq(OrderStatus.PENDING_PAYMENT.name()))
                .orderBy(SALES_ORDER.ORDERED_AT.desc(), SALES_ORDER.ID)
                .fetch(SALES_ORDER.ID).stream().map(OrderId::new).toList();
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public List<Order> findPendingByMemberId(MemberId memberId) {
        // 注文ごとに SQL を実行しないように、明細と税額の行も一緒に読む
        return dsl.select(SALES_ORDER, LINES_OF_ORDER, TAXES_OF_ORDER)
                .from(SALES_ORDER)
                .where(SALES_ORDER.MEMBER_ID.eq(memberId.value()), SALES_ORDER.STATUS.eq(OrderStatus.PENDING_PAYMENT.name()))
                .orderBy(SALES_ORDER.ORDERED_AT.desc(), SALES_ORDER.ID)
                .fetch(Records.mapping(this::restoreWith));
    }

    /**
     * 会員ごとのロックを、トランザクションの終わりまで取る。
     *
     * @param memberId 会員 ID
     */
    @Override
    public void lockForMember(MemberId memberId) {
        // 複数の支払待ちの注文を認めるので一意索引では防げない。トランザクションの終わりで解放される、会員 ID の advisory lock を使う
        AdvisoryLocks.lock(dsl, AdvisoryLockSpace.ORDER, memberId.value());
    }

    /**
     * 注文番号が使われているか。
     *
     * @param orderNumber 注文番号
     * @return 使われていれば true
     */
    @Override
    public boolean existsByOrderNumber(OrderNumber orderNumber) {
        return dsl.fetchExists(SALES_ORDER, SALES_ORDER.ORDER_NUMBER.eq(orderNumber.value()));
    }

// ============================== プライベートメソッド ==============================

    /**
     * 変わりうる項目（状態、キャンセルの申請、キャンセル）をレコードに書く。
     */
    private static void writeState(SalesOrderRecord record, Order.Snapshot snapshot) {
        record.setStatus(snapshot.status().name());
        writeRequest(record, snapshot.cancellationRequest());
        writeCancellation(record, snapshot.cancellation());
    }

    /**
     * キャンセルの申請をレコードに書く。
     *
     * <p>申請がなければ（null）、申請の項目は全て null にする。
     */
    private static void writeRequest(SalesOrderRecord record, @Nullable CancellationRequest request) {
        record.setCancellationRequestedAt(request == null ? null : request.requestedAt());
        record.setCancellationRequestReason(request == null ? null : request.reason());
        record.setCancellationRequestResult(request == null ? null : request.result().name());
        record.setCancellationDecidedAt(request == null ? null : request.decidedAt());
        var decidedBy = request == null ? null : request.decidedBy();
        record.setCancellationDecidedById(decidedBy == null ? null : decidedBy.id().value());
        record.setCancellationDecidedByName(decidedBy == null ? null : decidedBy.name());
    }

    /**
     * キャンセルをレコードに書く。
     *
     * <p>キャンセルがなければ（null）、キャンセルの項目は全て null にする。
     */
    private static void writeCancellation(SalesOrderRecord record, @Nullable Cancellation cancellation) {
        record.setCancelledAt(cancellation == null ? null : cancellation.cancelledAt());
        record.setCancellationKind(cancellation == null ? null : cancellation.kind().name());
        record.setCancellationReason(cancellation == null ? null : cancellation.reason());
        record.setCancellationRestocked(cancellation == null ? null : cancellation.restocked());
        var cancelledBy = cancellation == null ? null : cancellation.cancelledBy();
        record.setCancelledById(cancelledBy == null ? null : cancelledBy.id().value());
        record.setCancelledByName(cancelledBy == null ? null : cancelledBy.name());
    }

    /**
     * 明細と税率ごとの消費税額を保存する。
     */
    private void insertLines(Order.Snapshot snapshot) {
        var lines = dsl.insertInto(SALES_ORDER_LINE, SALES_ORDER_LINE.ORDER_ID, SALES_ORDER_LINE.LINE_NO,
                SALES_ORDER_LINE.VARIANT_ID, SALES_ORDER_LINE.PRODUCT_CODE, SALES_ORDER_LINE.VARIANT_CODE,
                SALES_ORDER_LINE.PRODUCT_NAME, SALES_ORDER_LINE.AXIS_VALUES, SALES_ORDER_LINE.UNIT_PRICE_EXCL_TAX,
                SALES_ORDER_LINE.RATE_PERCENT, SALES_ORDER_LINE.UNIT_PRICE_INCL_TAX, SALES_ORDER_LINE.QUANTITY,
                SALES_ORDER_LINE.SUBTOTAL);
        for (var line : snapshot.lines()) {
            lines = lines.values(snapshot.id().value(), (short) line.lineNo(), line.variantId().value(),
                    line.productCode(), line.variantCode(), line.productName(),
                    JSONB.valueOf(jsonMapper.writeValueAsString(line.axisValues())), line.unitPriceExclTax().yen(),
                    line.ratePercent(), line.unitPriceInclTax().yen(), line.quantity(), line.subtotal().yen());
        }
        lines.execute();

        var taxes = snapshot.amounts().taxes();
        if (!taxes.isEmpty()) {
            var insert = dsl.insertInto(SALES_ORDER_TAX, SALES_ORDER_TAX.ORDER_ID, SALES_ORDER_TAX.RATE_PERCENT,
                    SALES_ORDER_TAX.TAXABLE_AMOUNT, SALES_ORDER_TAX.TAX_AMOUNT);
            for (var tax : taxes) {
                insert = insert.values(snapshot.id().value(), tax.ratePercent(), tax.taxableAmount().yen(),
                        tax.taxAmount().yen());
            }
            insert.execute();
        }
    }

    /**
     * 注文のレコードと、その明細・税率ごとの消費税額から、注文を再構築する。
     */
    private Order restore(SalesOrderRecord record) {
        // 明細と税額の行は先に読む（DB の失敗を復元のエラーにしないため）
        var lineRecords = dsl.selectFrom(SALES_ORDER_LINE)
                .where(SALES_ORDER_LINE.ORDER_ID.eq(record.getId()))
                .orderBy(SALES_ORDER_LINE.LINE_NO)
                .fetch();
        var taxRecords = dsl.selectFrom(SALES_ORDER_TAX)
                .where(SALES_ORDER_TAX.ORDER_ID.eq(record.getId()))
                .orderBy(SALES_ORDER_TAX.RATE_PERCENT.desc())
                .fetch();
        return restoreWith(record, lineRecords, taxRecords);
    }

    /**
     * 読み終えた注文・明細・税率ごとの消費税額の行から、注文を再構築する。
     */
    private Order restoreWith(SalesOrderRecord record, Result<SalesOrderLineRecord> lineRecords,
                              Result<SalesOrderTaxRecord> taxRecords) {
        // 集約の全体を、集約を戻す共通の補助の中で作る（不変条件の違反と、例外のメッセージに DB の値が入る変換を、復元の失敗にする）
        return RestoreGuard.restore(AGGREGATE_NAME, () -> {
            var area = new AddressArea(record.getPrefectureCode(), record.getPrefectureName(), record.getMunicipalityCode(),
                    record.getMunicipalityName());
            var address = new ShippingAddress(record.getRecipientName(), record.getPostalCode(), area, record.getAddress(),
                    record.getPhone());
            return Order.restore(new Order.Snapshot(
                    new OrderId(record.getId()),
                    OrderNumber.of(record.getOrderNumber()),
                    new CheckoutId(record.getCheckoutId()),
                    new MemberId(record.getMemberId()),
                    record.getOrderedAt(),
                    OrderStatus.valueOf(record.getStatus()),
                    lineRecords.map(this::restoreLine),
                    restoreAmounts(record, taxRecords),
                    restoreShippingTax(record),
                    record.getEmail(),
                    address,
                    restoreBuyer(record),
                    restoreRequest(record),
                    restoreCancellation(record),
                    record.getVersion()));
        });
    }

    /**
     * 注文の明細を戻す。
     */
    private OrderLine restoreLine(SalesOrderLineRecord line) {
        return new OrderLine(
                line.getLineNo(),
                new VariantId(line.getVariantId()),
                line.getProductCode(),
                line.getVariantCode(),
                line.getProductName(),
                jsonMapper.readValue(line.getAxisValues().data(), AXIS_VALUES),
                Money.of(line.getUnitPriceExclTax()),
                normalize(line.getRatePercent()),
                Money.of(line.getUnitPriceInclTax()),
                line.getQuantity(),
                Money.of(line.getSubtotal()));
    }

    /**
     * 注文の金額を戻す。
     *
     * <p>税率ごとの消費税額は、税率の高い順（の表示の順）に読んだ行から作る。
     */
    private static Amounts restoreAmounts(SalesOrderRecord record, List<SalesOrderTaxRecord> taxRecords) {
        var taxes = taxRecords.stream()
                .map(tax -> new TaxAmount(normalize(tax.getRatePercent()), Money.of(tax.getTaxableAmount()),
                        Money.of(tax.getTaxAmount())))
                .toList();
        return new Amounts(Money.of(record.getItemsTotal()), Money.of(record.getShippingFee()),
                Money.of(record.getTotalAmount()), taxes);
    }

    /**
     * 送料の消費税を読む。
     *
     * <p>送料の消費税を保存する前に成立した注文は null。
     */
    private static @Nullable Money restoreShippingTax(SalesOrderRecord record) {
        var shippingTax = record.getShippingTax();
        return shippingTax == null ? null : Money.of(shippingTax);
    }

    /**
     * 注文時の年齢と性別を読む。
     *
     * <p>分からない項目は null。
     */
    private static BuyerProfile restoreBuyer(SalesOrderRecord record) {
        var age = record.getBuyerAge() == null ? null : record.getBuyerAge().intValue();
        var gender = record.getBuyerGender() == null ? null : Gender.valueOf(record.getBuyerGender());
        return new BuyerProfile(age, gender);
    }

    /**
     * キャンセルの申請を読む。
     *
     * <p>申請がなければ null。
     */
    private static @Nullable CancellationRequest restoreRequest(SalesOrderRecord record) {
        if (record.getCancellationRequestedAt() == null) {
            return null;
        }
        return new CancellationRequest(
                record.getCancellationRequestedAt(),
                record.getCancellationRequestReason(),
                CancellationRequest.Result.valueOf(record.getCancellationRequestResult()),
                record.getCancellationDecidedAt(),
                operatorOf(record.getCancellationDecidedById(), record.getCancellationDecidedByName()));
    }

    /**
     * キャンセルを読む。
     *
     * <p>キャンセルされていなければ null。
     */
    private static @Nullable Cancellation restoreCancellation(SalesOrderRecord record) {
        if (record.getCancelledAt() == null) {
            return null;
        }
        return new Cancellation(
                record.getCancelledAt(),
                CancellationKind.valueOf(record.getCancellationKind()),
                record.getCancellationReason(),
                operatorOf(record.getCancelledById(), record.getCancelledByName()),
                record.getCancellationRestocked());
    }

    /**
     * DB の率（小数第 2 位までの桁を持つ）を、末尾の 0 を除いた形にそろえる（10.00 → 10）。
     */
    private static BigDecimal normalize(BigDecimal ratePercent) {
        var stripped = ratePercent.stripTrailingZeros();
        return stripped.scale() < 0 ? stripped.setScale(0) : stripped;
    }

    /**
     * 操作した運営者。
     *
     * <p>記録を始める前の行は空なので null。
     */
    private static @Nullable Operator operatorOf(@Nullable UUID id, String name) {
        return id == null ? null : new Operator(new OperatorId(id), name);
    }
}
