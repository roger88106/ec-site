package com.ecsite.module.order.presentation;

import com.ecsite.api.store.model.Amounts;
import com.ecsite.api.store.model.AxisValue;
import com.ecsite.api.store.model.Cancellation;
import com.ecsite.api.store.model.CancellationKind;
import com.ecsite.api.store.model.CancellationRequest;
import com.ecsite.api.store.model.Carrier;
import com.ecsite.api.store.model.Checkout;
import com.ecsite.api.store.model.Order;
import com.ecsite.api.store.model.OrderActions;
import com.ecsite.api.store.model.OrderLine;
import com.ecsite.api.store.model.OrderStatus;
import com.ecsite.api.store.model.OrderSummary;
import com.ecsite.api.store.model.OrderSummaryPage;
import com.ecsite.api.store.model.PaymentPage;
import com.ecsite.api.store.model.PendingOrderList;
import com.ecsite.api.store.model.PlaceOrderRequest;
import com.ecsite.api.store.model.QuoteItem;
import com.ecsite.api.store.model.Shipment;
import com.ecsite.api.store.model.ShipmentStatus;
import com.ecsite.api.store.model.ShippingAddress;
import com.ecsite.api.store.model.StartCheckoutRequest;
import com.ecsite.api.store.model.TaxAmount;
import com.ecsite.api.store.model.UnpurchasableReason;
import com.ecsite.common.conversion.EnumConversion;
import com.ecsite.common.model.id.MemberId;
import com.ecsite.common.model.id.OrderId;
import com.ecsite.common.model.value.Money;
import com.ecsite.common.paging.PageResult;
import com.ecsite.common.presentation.ApiDateTimes;
import com.ecsite.common.presentation.StorePrices;
import com.ecsite.common.security.AuthenticatedMember;
import com.ecsite.module.order.application.model.command.PlaceOrderCommand;
import com.ecsite.module.order.application.model.view.CheckoutView;
import com.ecsite.module.order.application.model.view.OrderDetailView;
import com.ecsite.module.order.application.model.view.OrderListItemView;
import com.ecsite.module.order.application.model.view.OrderShipment;
import com.ecsite.module.order.domain.checkout.CheckoutId;
import com.ecsite.module.order.domain.quote.Quote;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Component;

import java.net.URI;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * 店舗の注文 API のマッパー
 *
 * <p>店舗の注文手続き・注文の API のレスポンスと、アプリケーション層のモデルを変換する。
 */
@Component
class StoreOrderMapper {

    /**
     * 注文手続きのレスポンスに変換する。
     *
     * @param view 注文手続きの表示
     * @return 注文手続きのレスポンス
     */
    Checkout toCheckout(CheckoutView view) {
        return new Checkout()
                .id(view.id().value())
                .items(toQuoteItems(view.quote()))
                .amounts(toAmounts(view.quote().amounts()))
                .expiresAt(ApiDateTimes.toOffsetDateTime(view.expiresAt()))
                .orderId(view.orderId() == null ? null : view.orderId().value());
    }

    /**
     * 注文のコマンドに変換する。
     *
     * @param checkoutId 注文手続き ID
     * @param request    注文のリクエスト
     * @param memberId   会員 ID
     * @param member     token の会員（連絡先のメールアドレス、確認済みか、生年月日、性別）
     * @return 注文のコマンド
     */
    PlaceOrderCommand toPlaceOrderCommand(UUID checkoutId, PlaceOrderRequest request, MemberId memberId,
                                          AuthenticatedMember member) {
        var address = request.getShippingAddress();
        return new PlaceOrderCommand(
                new CheckoutId(checkoutId),
                memberId,
                member.email(),
                member.emailVerified(),
                address.getName(),
                address.getPostalCode(),
                address.getPrefectureCode(),
                address.getMunicipalityCode(),
                address.getAddress(),
                address.getPhone(),
                Money.of(request.getExpectedTotal()),
                member.birthdate(),
                member.gender());
    }

    /**
     * 確認した注文の ID に変換する。
     *
     * <p>本文も一覧もなければ空。
     *
     * @param request 開始のリクエスト。本文がなければ null
     * @return 確認した注文の ID
     */
    Set<OrderId> toAcknowledgedOrderIds(@Nullable StartCheckoutRequest request) {
        if (request == null || request.getAcknowledgedOrderIds() == null) {
            return Set.of();
        }
        // API の契約では一覧の要素に null を指定できる（nullable）。null はどの注文とも一致しないので、除いてから識別子にする
        var orderIds = new HashSet<OrderId>();
        for (var orderId : request.getAcknowledgedOrderIds()) {
            if (orderId != null) {
                orderIds.add(new OrderId(orderId));
            }
        }
        return orderIds;
    }

    /**
     * 支払画面のレスポンスに変換する。
     *
     * @param url 支払画面の URL
     * @return 支払画面のレスポンス
     */
    PaymentPage toPaymentPage(String url) {
        return new PaymentPage().url(URI.create(url));
    }

    /**
     * 支払待ちの注文の一覧のレスポンスに変換する。
     *
     * @param views 注文の詳細
     * @return 支払待ちの注文の一覧のレスポンス
     */
    PendingOrderList toPendingOrderList(List<OrderDetailView> views) {
        return new PendingOrderList().items(views.stream().map(this::toOrder).toList());
    }

    /**
     * 注文のレスポンスに変換する。
     *
     * <p>キャンセルの申請・キャンセル・出荷がなければ、その項目を返さない。
     * 支払の期限は、支払待ちのときだけ返す。出荷はキャンセルの後も返す。
     *
     * @param view 注文の詳細
     * @return 注文のレスポンス
     */
    Order toOrder(OrderDetailView view) {
        var payment = view.payment();
        var shipment = view.shipment();
        var response = new Order()
                .id(view.id().value())
                .orderNumber(view.orderNumber().value())
                .orderedAt(ApiDateTimes.toOffsetDateTime(view.orderedAt()))
                .status(toStatus(view.status()))
                .lines(view.lines().stream().map(StoreOrderMapper::toLine).toList())
                .amounts(toAmounts(view.amounts()))
                .email(view.email())
                .shippingAddress(toAddress(view.shippingAddress()))
                .actions(toActions(view.actions()));
        if (view.awaitingPayment() && payment != null) {
            response.paymentDeadline(ApiDateTimes.toOffsetDateTime(payment.deadline()));
        }
        if (view.cancellationRequest() != null) {
            response.cancellationRequest(toCancellationRequest(view.cancellationRequest()));
        }
        if (view.cancellation() != null) {
            response.cancellation(toCancellation(view.cancellation()));
        }
        // 出荷はキャンセルの後も返す（画面は注文の状態で出し分ける）
        if (shipment != null) {
            response.shipment(toShipment(shipment));
        }
        return response;
    }

    /**
     * 見積もりの品目のレスポンスに変換する。
     *
     * @param quote 見積もり
     * @return 品目のレスポンス
     */
    List<QuoteItem> toQuoteItems(Quote quote) {
        return quote.items().stream().map(StoreOrderMapper::toQuoteItem).toList();
    }

    /**
     * 金額の内訳のレスポンスに変換する。
     *
     * @param amounts 金額の内訳
     * @return 金額の内訳のレスポンス
     */
    Amounts toAmounts(com.ecsite.module.order.domain.quote.Amounts amounts) {
        return new Amounts()
                .itemsTotal(amounts.itemsTotal().yen())
                .shippingFee(amounts.shippingFee().yen())
                .total(amounts.total().yen())
                .taxes(amounts.taxes().stream().map(StoreOrderMapper::toTaxAmount).toList());
    }

    /**
     * 自分の注文の一覧のレスポンスに変換する。
     *
     * @param page 注文の一覧
     * @return 注文の一覧のレスポンス
     */
    OrderSummaryPage toOrderSummaryPage(PageResult<OrderListItemView> page) {
        return new OrderSummaryPage()
                .page(page.page())
                .size(page.size())
                .totalItems(page.totalItems())
                .totalPages(page.totalPages())
                .items(page.items().stream().map(StoreOrderMapper::toSummary).toList());
    }

    /**
     * 注文の状態。
     */
    static OrderStatus toStatus(com.ecsite.module.order.domain.order.OrderStatus status) {
        return EnumConversion.byName(status, OrderStatus.class);
    }

    /**
     * キャンセルの種類。
     */
    static CancellationKind toKind(com.ecsite.module.order.domain.order.vo.CancellationKind kind) {
        return EnumConversion.byName(kind, CancellationKind.class);
    }

    /**
     * 配送業者。
     */
    static Carrier toCarrier(com.ecsite.module.order.domain.order.Carrier carrier) {
        return EnumConversion.byName(carrier, Carrier.class);
    }

    /**
     * 配送状態。
     */
    static ShipmentStatus toShipmentStatus(OrderShipment.Status status) {
        return EnumConversion.byName(status, ShipmentStatus.class);
    }

    /**
     * 買えない理由。
     */
    static UnpurchasableReason toReason(com.ecsite.module.order.domain.quote.UnpurchasableReason reason) {
        return EnumConversion.byName(reason, UnpurchasableReason.class);
    }

    /**
     * キャンセルの申請の結果。
     */
    static CancellationRequest.ResultEnum toResult(
            com.ecsite.module.order.domain.order.vo.CancellationRequest.Result result) {
        return EnumConversion.byName(result, CancellationRequest.ResultEnum.class);
    }

// ============================== プライベートメソッド ==============================

    /**
     * 見積もりの品目 1 件。
     *
     * <p>画像と購入できない理由は、null でも項目として返す。
     */
    private static QuoteItem toQuoteItem(com.ecsite.module.order.domain.quote.QuoteItem item) {
        var variant = item.variant();
        return new QuoteItem()
                .variantId(variant.variantId().value())
                .productId(variant.productId().value())
                .productName(variant.productName())
                .axisValues(variant.axisValues().stream().map(StoreOrderMapper::toAxisValue).toList())
                .imageUrl(variant.imageUrl())
                .unitPrice(StorePrices.of(item.unitPriceInclTax(), variant.priceExclTax()))
                .quantity(item.quantity())
                .subtotal(item.subtotal().yen())
                .purchasable(item.purchasable())
                .unpurchasableReason(item.unpurchasableReason() == null ? null : toReason(item.unpurchasableReason()));
    }

    /**
     * 注文明細 1 件（注文時点の写し）。
     */
    private static OrderLine toLine(com.ecsite.module.order.domain.order.vo.OrderLine line) {
        return new OrderLine()
                .productCode(line.productCode())
                .variantCode(line.variantCode())
                .productName(line.productName())
                .axisValues(line.axisValues().stream().map(StoreOrderMapper::toAxisValue).toList())
                .unitPrice(StorePrices.of(line.unitPriceInclTax(), line.unitPriceExclTax()))
                .ratePercent(line.ratePercent())
                .quantity(line.quantity())
                .subtotal(line.subtotal().yen());
    }

    /**
     * 1 つの税率の消費税額。
     */
    private static TaxAmount toTaxAmount(com.ecsite.module.order.domain.quote.TaxAmount tax) {
        return new TaxAmount()
                .ratePercent(tax.ratePercent())
                .taxableAmount(tax.taxableAmount().yen())
                .taxAmount(tax.taxAmount().yen());
    }

    /**
     * お届け先。
     */
    private static ShippingAddress toAddress(com.ecsite.module.order.domain.order.vo.ShippingAddress address) {
        return new ShippingAddress()
                .name(address.name())
                .postalCode(address.postalCode())
                .prefectureCode(address.area().prefectureCode())
                .prefectureName(address.area().prefectureName())
                .municipalityCode(address.area().municipalityCode())
                .municipalityName(address.area().municipalityName())
                .address(address.address())
                .phone(address.phone());
    }

    /**
     * キャンセルの申請。
     */
    private static CancellationRequest toCancellationRequest(
            com.ecsite.module.order.domain.order.vo.CancellationRequest request) {
        return new CancellationRequest()
                .requestedAt(ApiDateTimes.toOffsetDateTime(request.requestedAt()))
                .reason(request.reason())
                .result(toResult(request.result()));
    }

    /**
     * 画面の操作の可否。
     */
    private static OrderActions toActions(OrderDetailView.Actions actions) {
        return new OrderActions()
                .requestCancellation(actions.cancellationRequestable())
                .pay(actions.payable());
    }

    /**
     * キャンセル。
     */
    private static Cancellation toCancellation(com.ecsite.module.order.domain.order.vo.Cancellation cancellation) {
        return new Cancellation()
                .cancelledAt(ApiDateTimes.toOffsetDateTime(cancellation.cancelledAt()))
                .kind(toKind(cancellation.kind()));
    }

    /**
     * 出荷。
     */
    private static Shipment toShipment(OrderShipment shipment) {
        return new Shipment()
                .carrier(toCarrier(shipment.carrier()))
                .trackingNumber(shipment.trackingNumber())
                .status(toShipmentStatus(shipment.status()));
    }

    /**
     * 軸の名前と値。
     */
    private static AxisValue toAxisValue(com.ecsite.module.order.domain.quote.AxisValue axis) {
        return new AxisValue()
                .name(axis.name())
                .value(axis.value());
    }

    /**
     * 自分の注文の一覧の 1 件。
     *
     * <p>支払の期限は支払待ちのときだけ、配送状態は出荷したときだけ返す。
     */
    private static OrderSummary toSummary(OrderListItemView item) {
        var view = item.order();
        var payment = item.payment();
        var shipment = item.shipment();
        var summary = new OrderSummary()
                .id(view.id().value())
                .orderNumber(view.orderNumber())
                .orderedAt(ApiDateTimes.toOffsetDateTime(view.orderedAt()))
                .totalAmount(view.total().yen())
                .status(toStatus(view.status()));
        if (item.awaitingPayment() && payment != null) {
            summary.paymentDeadline(ApiDateTimes.toOffsetDateTime(payment.deadline()));
        }
        if (shipment != null) {
            summary.shipmentStatus(toShipmentStatus(shipment.status()));
        }
        return summary;
    }
}
