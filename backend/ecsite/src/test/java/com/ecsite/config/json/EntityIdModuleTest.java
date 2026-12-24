package com.ecsite.config.json;

import com.ecsite.common.model.base.EntityId;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Named;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import tools.jackson.databind.exc.InvalidFormatException;
import tools.jackson.databind.exc.MismatchedInputException;
import tools.jackson.databind.exc.ValueInstantiationException;
import tools.jackson.databind.json.JsonMapper;

import java.util.Locale;
import java.util.UUID;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.catchThrowable;

/**
 * 識別子の型の JSON の単体テスト
 *
 * <p>{@link EntityId} の実装が、UUID の文字列として書かれ、その文字列から読めることと、読めない入力を拒否することを確認する。
 */
class EntityIdModuleTest {

    // ============================== 定数 ==============================

    /**
     * 識別子の値
     */
    private static final UUID VALUE = UUID.fromString("0b1f4c52-6d7e-4f0a-9a31-2c8d5e7b9a10");

    /**
     * 正規の UUID の形の文字数
     *
     * <p>本番の定数が見えないので、境界の 35 文字と 37 文字を作るために置く。
     */
    private static final int UUID_LENGTH = 36;

    // ============================== Bean ==============================

    /**
     * 識別子のモジュールを登録した JSON の変換
     */
    private final JsonMapper mapper = JsonMapper.builder().addModule(new EntityIdModule()).build();

    // ============================== テスト ==============================

    @Test
    @DisplayName("識別子は、UUID の文字列で書く")
    void writesAsUuidString() {
        // 操作と確認：UUID の文字列になる
        assertThat(mapper.writeValueAsString(new SampleId(VALUE))).isEqualTo("\"" + VALUE + "\"");
    }

    @Test
    @DisplayName("識別子を項目に持つ record は、項目を UUID の文字列で書く")
    void writesFieldAsUuidString() {
        // 操作と確認：項目の値が UUID の文字列になる
        assertThat(mapper.writeValueAsString(new Holder(new SampleId(VALUE)))).isEqualTo("{\"sampleId\":\"" + VALUE + "\"}");
    }

    @Test
    @DisplayName("UUID の文字列から、識別子を読める")
    void readsFromUuidString() {
        // 操作と確認：識別子になる
        assertThat(mapper.readValue("\"" + VALUE + "\"", SampleId.class)).isEqualTo(new SampleId(VALUE));
    }

    @Test
    @DisplayName("識別子を項目に持つ record を、JSON から読める")
    void readsFieldFromUuidString() {
        // 操作と確認：項目が識別子になる
        assertThat(mapper.readValue("{\"sampleId\":\"" + VALUE + "\"}", Holder.class)).isEqualTo(new Holder(new SampleId(VALUE)));
    }

    @Test
    @DisplayName("JSON の null は、null として読む")
    void readsNullAsNull() {
        // 操作と確認：識別子でなく null になる
        assertThat(mapper.readValue("null", SampleId.class)).isNull();
    }

    @Test
    @DisplayName("識別子を項目に持つ record の、JSON の null の項目は、null として読む")
    void readsNullFieldAsNull() {
        // 操作と確認：項目が null になる
        assertThat(mapper.readValue("{\"sampleId\":null}", Holder.class)).isEqualTo(new Holder(null));
    }

    @ParameterizedTest(name = "「{0}」")
    @ValueSource(strings = {"\"not-a-uuid\"", "\"\"", "123", "true"})
    @DisplayName("UUID の文字列でない値は、値の形の誤りの例外で拒否する")
    void rejectsNonUuid(String json) {
        // 操作と確認：値の形の誤りの例外になる（API では 500 でなく 400 の形のエラーにできる）
        assertThatThrownBy(() -> mapper.readValue(json, SampleId.class)).isInstanceOf(InvalidFormatException.class);
    }

    @ParameterizedTest(name = "「{0}」")
    @MethodSource("nonStringJsons")
    @DisplayName("値がオブジェクトか配列のときは、入力の型の不一致の例外で拒否し、文字列でないことを示す")
    void rejectsObjectAndArrayAsMismatchedInput(String json) {
        // 操作：単独の値として読む
        Throwable thrown = catchThrowable(() -> mapper.readValue(json, SampleId.class));

        // 確認：値の形の誤りでなく入力の型の不一致で、文字列でないことをメッセージが示す
        assertMismatchedAsNonString(thrown);
    }

    @ParameterizedTest(name = "「{0}」")
    @MethodSource("nonStringJsons")
    @DisplayName("識別子を項目に持つ record の、オブジェクトか配列の項目は、入力の型の不一致の例外で拒否し、文字列でないことを示す")
    void rejectsObjectAndArrayFieldAsMismatchedInput(String json) {
        // 操作：項目の値として読む
        Throwable thrown = catchThrowable(() -> mapper.readValue("{\"sampleId\":" + json + "}", Holder.class));

        // 確認：値の形の誤りでなく入力の型の不一致で、文字列でないことをメッセージが示す
        assertMismatchedAsNonString(thrown);
    }

    @ParameterizedTest(name = "「{0}」")
    @MethodSource("notCanonicalUuidTexts")
    @DisplayName("36 文字の UUID の形でない文字列は、値の形の誤りの例外で拒否する")
    void rejectsNonCanonicalUuidText(String json) {
        // 操作と確認：UUID.fromString が受け付ける形も含めて、値の形の誤りの例外になる
        assertThatThrownBy(() -> mapper.readValue(json, SampleId.class)).isInstanceOf(InvalidFormatException.class);
    }

    @Test
    @DisplayName("大文字の 36 文字の UUID の文字列は、小文字の形と同じ識別子として読める")
    void readsUpperCaseUuidString() {
        // 操作と確認：小文字の形と同じ識別子になる
        assertThat(mapper.readValue("\"" + VALUE.toString().toUpperCase(Locale.ROOT) + "\"", SampleId.class))
                .isEqualTo(new SampleId(VALUE));
    }

    @Test
    @DisplayName("コンストラクターが拒否する値は、生成の例外で拒否する")
    void rejectsValueRejectedByConstructor() {
        // 操作と確認：コンストラクターの例外が、生成の例外に包まれる
        assertThatThrownBy(() -> mapper.readValue("\"" + new UUID(0, 0) + "\"", StrictId.class))
                .isInstanceOf(ValueInstantiationException.class)
                .hasRootCauseInstanceOf(IllegalArgumentException.class);
    }

    @Test
    @DisplayName("UUID 1 つのコンストラクターがない record は、UUID の文字列で書かない")
    void doesNotWriteRecordWithoutUuidConstructorAsString() {
        // 操作と確認：この設定の対象にならず、項目を持つ JSON の object になる
        assertThat(mapper.writeValueAsString(new TwoFieldsId(VALUE, "x")))
                .isEqualTo("{\"value\":\"" + VALUE + "\",\"extra\":\"x\"}");
    }

    @Test
    @DisplayName("UUID 1 つのコンストラクターがない record は、UUID の文字列から読まない")
    void doesNotReadRecordWithoutUuidConstructorFromString() {
        // 操作と確認：この設定の対象にならないので、UUID の文字列からは作れない
        assertThatThrownBy(() -> mapper.readValue("\"" + VALUE + "\"", TwoFieldsId.class)).isNotNull();
    }

    // ============================== 確認の補助 ==============================

    /**
     * 入力の型の不一致の例外で、値が文字列でないことを示していることを確認する。
     *
     * <ul>
     *   <li>値の形の誤りの例外（入力の型の不一致の例外のサブクラス）ではない
     *   <li>メッセージが、文字列ではないことを示し、UUID の文字列ではないとは書いていない
     * </ul>
     *
     * @param thrown 読んだときの例外
     */
    private static void assertMismatchedAsNonString(Throwable thrown) {
        assertThat(thrown)
                .isInstanceOf(MismatchedInputException.class)
                .isNotInstanceOf(InvalidFormatException.class)
                .hasMessageContaining("文字列ではない")
                .hasMessageNotContaining("UUID の文字列ではない");
    }

    // ============================== 準備の補助 ==============================

    /**
     * 値がオブジェクトの場合と配列の場合の JSON
     *
     * @return 場合の名前を付けた JSON
     */
    private static Stream<Arguments> nonStringJsons() {
        return Stream.of(
                Arguments.of(Named.of("オブジェクト", "{\"a\":1}")),
                Arguments.of(Named.of("空のオブジェクト", "{}")),
                Arguments.of(Named.of("配列", "[1]")),
                Arguments.of(Named.of("空の配列", "[]")));
    }

    /**
     * 36 文字の UUID の形でない文字列の場合の JSON
     *
     * @return 場合の名前を付けた JSON
     */
    private static Stream<Arguments> notCanonicalUuidTexts() {
        String canonical = VALUE.toString();
        return Stream.of(
                of("短い形", "1-2-3-4-5"),
                of("35 文字（正規の形の最後の 1 桁を除く）", canonical.substring(0, UUID_LENGTH - 1)),
                of("37 文字（正規の形の最後に 1 桁を加える）", canonical + "0"),
                of("36 文字でハイフンの位置が違う", "0b1f4c526-d7e-4f0a-9a31-2c8d5e7b9a10"),
                of("前に空白を含む", " " + canonical),
                of("後ろに空白を含む", canonical + " "),
                of("36 文字で 16 進数でない文字を含む", canonical.substring(0, UUID_LENGTH - 1) + "g"));
    }

    /**
     * 場合の名前と、文字列の値の JSON から、テストの引数を作る。
     *
     * @param name 場合の名前
     * @param text JSON の文字列の中身
     * @return 場合の名前を付けた JSON
     */
    private static Arguments of(String name, String text) {
        return Arguments.of(Named.of(name, "\"" + text + "\""));
    }

    /**
     * テストの中だけの識別子の型
     *
     * @param value UUID
     */
    record SampleId(UUID value) implements EntityId {
    }

    /**
     * 特定の値を拒否する、テストの中だけの識別子の型
     *
     * @param value UUID（全て 0 は拒否する）
     */
    record StrictId(UUID value) implements EntityId {

        StrictId {
            if (value.equals(new UUID(0, 0))) {
                throw new IllegalArgumentException("全て 0 は使えない");
            }
        }
    }

    /**
     * UUID 1 つのコンストラクターを持たない、テストの中だけの識別子の型
     *
     * @param value UUID
     * @param extra 余分な項目
     */
    record TwoFieldsId(UUID value, String extra) implements EntityId {
    }

    /**
     * 識別子を項目に持つ record
     *
     * @param sampleId 識別子
     */
    record Holder(SampleId sampleId) {
    }
}
