package com.ecsite.module.order.domain.order.vo;

import com.ecsite.common.error.exception.BusinessException;
import com.ecsite.common.model.value.BoundedText;
import com.ecsite.module.order.domain.OrderErrorCode;
import lombok.NonNull;
import org.jmolecules.ddd.annotation.ValueObject;

import java.util.List;
import java.util.regex.Pattern;

/**
 * お届け先
 *
 * <p>郵便番号と電話番号はハイフンを除いた数字で持つ。都道府県と市区町村がマスターデータにあるかは確認しない。
 *
 * @param name       氏名（{@value #NAME_MAX_LENGTH} 文字まで）
 * @param postalCode 郵便番号（数字 {@value #POSTAL_CODE_DIGITS} 桁）
 * @param area       都道府県と市区町村（コードと注文の時点の名前）
 * @param address    市区町村より下の住所（{@value #ADDRESS_MAX_LENGTH} 文字まで）
 * @param phone      電話番号（数字 {@value #PHONE_MIN_DIGITS}〜{@value #PHONE_MAX_DIGITS} 桁）
 */
@ValueObject
public record ShippingAddress(String name, @NonNull String postalCode, @NonNull AddressArea area, String address, @NonNull String phone) {

    /**
     * 氏名の最大の文字数
     */
    static final int NAME_MAX_LENGTH = 50;

    /**
     * 住所の最大の文字数
     */
    static final int ADDRESS_MAX_LENGTH = 200;

    /**
     * 郵便番号の桁数（ハイフンを除く）
     */
    public static final int POSTAL_CODE_DIGITS = 7;

    /**
     * 電話番号の桁数の下限（ハイフンを除く）
     */
    public static final int PHONE_MIN_DIGITS = 10;

    /**
     * 電話番号の桁数の上限（ハイフンを除く）
     */
    public static final int PHONE_MAX_DIGITS = 11;

    /**
     * 郵便番号のハイフンの前の桁数
     */
    private static final int POSTAL_CODE_HEAD_DIGITS = 3;

    /**
     * ハイフンを含む郵便番号の形（ハイフンは前の桁の後だけ）
     */
    private static final Pattern POSTAL_CODE_WITH_HYPHEN = Pattern.compile("\\d{%d}-\\d{%d}"
            .formatted(POSTAL_CODE_HEAD_DIGITS, POSTAL_CODE_DIGITS - POSTAL_CODE_HEAD_DIGITS));

    /**
     * 郵便番号の形（ハイフンを除いた数字の桁数）
     */
    private static final Pattern POSTAL_CODE = Pattern.compile("\\d{%d}".formatted(POSTAL_CODE_DIGITS));

    /**
     * 電話番号の形（ハイフンを除いた数字の桁数）
     */
    private static final Pattern PHONE_DIGITS = Pattern.compile("\\d{%d,%d}".formatted(PHONE_MIN_DIGITS, PHONE_MAX_DIGITS));

    /**
     * コンストラクタ。
     *
     * <p>郵便番号と電話番号は、ハイフンを除いた後の形で受け取る。
     *
     * @param name       氏名
     * @param postalCode 郵便番号（ハイフンのない数字）
     * @param area       都道府県と市区町村
     * @param address    市区町村より下の住所
     * @param phone      電話番号（ハイフンのない数字）
     * @throws BusinessException 氏名が正しくない（{@code INVALID_RECIPIENT_NAME}）
     * @throws BusinessException 郵便番号が正しくない（{@code INVALID_POSTAL_CODE}）
     * @throws BusinessException 住所が正しくない（{@code INVALID_ADDRESS}）
     * @throws BusinessException 電話番号が正しくない（{@code INVALID_PHONE_NUMBER}）
     */
    public ShippingAddress {
        if (!BoundedText.isFilledWithin(name, NAME_MAX_LENGTH)) {
            throw BusinessException.of(OrderErrorCode.INVALID_RECIPIENT_NAME, List.of(NAME_MAX_LENGTH));
        }
        if (!POSTAL_CODE.matcher(postalCode).matches()) {
            throw BusinessException.of(OrderErrorCode.INVALID_POSTAL_CODE, List.of(POSTAL_CODE_DIGITS));
        }
        if (!BoundedText.isFilledWithin(address, ADDRESS_MAX_LENGTH)) {
            throw BusinessException.of(OrderErrorCode.INVALID_ADDRESS, List.of(ADDRESS_MAX_LENGTH));
        }
        if (!PHONE_DIGITS.matcher(phone).matches()) {
            throw BusinessException.of(OrderErrorCode.INVALID_PHONE_NUMBER, List.of(PHONE_MIN_DIGITS, PHONE_MAX_DIGITS));
        }
    }

    /**
     * 入力からお届け先を作る。
     *
     * <p>郵便番号と電話番号のハイフンを除く。
     *
     * @param name       氏名
     * @param postalCode 郵便番号（ハイフンは任意）
     * @param area       都道府県と市区町村（マスターデータで確認したもの）
     * @param address    市区町村より下の住所
     * @param phone      電話番号（ハイフンは任意）
     * @return お届け先
     * @throws BusinessException 氏名が正しくない（{@code INVALID_RECIPIENT_NAME}）
     * @throws BusinessException 郵便番号が正しくない（{@code INVALID_POSTAL_CODE}）
     * @throws BusinessException 住所が正しくない（{@code INVALID_ADDRESS}）
     * @throws BusinessException 電話番号が正しくない（{@code INVALID_PHONE_NUMBER}）
     */
    public static ShippingAddress of(String name, String postalCode, AddressArea area, String address, String phone) {
        return new ShippingAddress(name, normalizePostalCode(postalCode), area, address, phone.replace("-", ""));
    }

    /**
     * 郵便番号のハイフンを除く。
     *
     * <p>ハイフンが前の桁の後にないときは、そのまま返す（コンストラクターが形の違いとして拒否する）。
     */
    private static String normalizePostalCode(String postalCode) {
        return POSTAL_CODE_WITH_HYPHEN.matcher(postalCode).matches() ? postalCode.replace("-", "") : postalCode;
    }
}
