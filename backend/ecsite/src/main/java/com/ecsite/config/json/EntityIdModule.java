package com.ecsite.config.json;

import com.ecsite.common.model.base.EntityId;
import com.fasterxml.jackson.annotation.JsonFormat;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Component;
import tools.jackson.core.JsonGenerator;
import tools.jackson.core.JsonParser;
import tools.jackson.databind.BeanDescription;
import tools.jackson.databind.DeserializationConfig;
import tools.jackson.databind.DeserializationContext;
import tools.jackson.databind.JavaType;
import tools.jackson.databind.SerializationConfig;
import tools.jackson.databind.SerializationContext;
import tools.jackson.databind.ValueDeserializer;
import tools.jackson.databind.ValueSerializer;
import tools.jackson.databind.deser.Deserializers;
import tools.jackson.databind.module.SimpleModule;
import tools.jackson.databind.ser.Serializers;
import tools.jackson.databind.ser.std.StdSerializer;

import java.lang.reflect.Constructor;
import java.lang.reflect.InvocationTargetException;
import java.util.Set;
import java.util.UUID;
import java.util.stream.IntStream;

/**
 * 識別子の型の JSON の設定
 *
 * <p>{@link EntityId} を実装する、UUID 1 つのコンストラクターを持つ record を、UUID の文字列として書く。
 * 読むときは、UUID の文字列から、そのコンストラクターで作る。書く型と読む型は同じ。
 * Spring Boot が、Bean のこのモジュールをアプリの {@code JsonMapper} に登録する。
 * domain の型には Jackson の注釈を付けない。
 */
@Component
class EntityIdModule extends SimpleModule {

    /**
     * モジュールを作る。
     */
    EntityIdModule() {
        super("EntityIdModule");
    }

    @Override
    public void setupModule(SetupContext context) {
        super.setupModule(context);
        context.addSerializers(new EntityIdSerializers());
        context.addDeserializers(new EntityIdDeserializers());
    }

    /**
     * 書く側と読む側が対象にする型の、UUID 1 つのコンストラクターを返す。
     *
     * @param type 調べる型
     * @return {@link EntityId} を実装する、UUID 1 つのコンストラクターを持つ record ならそのコンストラクター。対象でなければ null
     */
    private static @Nullable Constructor<?> entityIdConstructor(Class<?> type) {
        if (!EntityId.class.isAssignableFrom(type) || !type.isRecord()) {
            return null;
        }
        try {
            return type.getDeclaredConstructor(UUID.class);
        } catch (NoSuchMethodException e) {
            return null;
        }
    }

    /**
     * {@link EntityId} の実装の書き方を返す。
     */
    private static final class EntityIdSerializers extends Serializers.Base {

        @Override
        public @Nullable ValueSerializer<?> findSerializer(SerializationConfig config, JavaType type,
                                                           BeanDescription.Supplier beanDescRef, JsonFormat.Value formatOverrides) {
            return entityIdConstructor(type.getRawClass()) != null ? new EntityIdSerializer() : null;
        }
    }

    /**
     * {@link EntityId} の実装を、UUID の文字列で書く。
     */
    private static final class EntityIdSerializer extends StdSerializer<EntityId> {

        /**
         * 書き方を作る。
         */
        EntityIdSerializer() {
            super(EntityId.class);
        }

        @Override
        public void serialize(EntityId value, JsonGenerator gen, SerializationContext provider) {
            gen.writeString(value.value().toString());
        }
    }

    /**
     * {@link EntityId} の実装の読み方を返す。
     */
    private static final class EntityIdDeserializers extends Deserializers.Base {

        @Override
        public boolean hasDeserializerFor(DeserializationConfig config, Class<?> valueType) {
            return entityIdConstructor(valueType) != null;
        }

        @Override
        public @Nullable ValueDeserializer<?> findBeanDeserializer(JavaType type, DeserializationConfig config, BeanDescription.Supplier beanDescRef) {
            Class<?> raw = type.getRawClass();
            Constructor<?> constructor = entityIdConstructor(raw);
            if (constructor == null) {
                return null;
            }
            constructor.setAccessible(true);
            return new EntityIdDeserializer(raw, constructor);
        }
    }

    /**
     * UUID の文字列から、{@link EntityId} の実装を作る。
     *
     * <p>読むのは、{@link #UUID_TEXT_LENGTH} 文字の UUID の形（16 進数の桁をハイフンで区切った形。英字は大文字と小文字の両方）だけ。
     * 値がオブジェクトか配列のときは、入力の型の不一致の例外にする。
     */
    @RequiredArgsConstructor
    private static final class EntityIdDeserializer extends ValueDeserializer<Object> {

        /**
         * UUID の文字列の長さ
         */
        private static final int UUID_TEXT_LENGTH = 36;

        /**
         * UUID の文字列で、ハイフンがある位置
         */
        private static final Set<Integer> HYPHEN_POSITIONS = Set.of(8, 13, 18, 23);

        /**
         * 16 進数の桁に使える文字（大文字と小文字）
         */
        private static final String HEX_DIGITS = "0123456789abcdefABCDEF";

        /**
         * 作る型
         */
        private final Class<?> type;

        /**
         * 作る型の、UUID 1 つのコンストラクター
         */
        private final Constructor<?> constructor;

        @Override
        public Object deserialize(JsonParser p, DeserializationContext ctxt) {
            // オブジェクトと配列は文字列に直せず、形の誤りでなく型の不一致として報告する
            if (p.currentToken().isStructStart()) {
                return ctxt.handleUnexpectedToken(ctxt.constructType(type), p.currentToken(), p,
                        "識別子の値は文字列ではない");
            }
            String text = p.getValueAsString();
            // UUID.fromString は短い形も受け付けるので、正規の形かを先に確認する
            if (!isUuidText(text)) {
                return ctxt.handleWeirdStringValue(type, text, "UUID の文字列ではない");
            }
            UUID uuid = UUID.fromString(text);
            try {
                return constructor.newInstance(uuid);
            } catch (InvocationTargetException e) {
                return ctxt.handleInstantiationProblem(type, uuid, e.getCause());
            } catch (ReflectiveOperationException e) {
                return ctxt.handleInstantiationProblem(type, uuid, e);
            }
        }

        /**
         * 文字列が、{@link #UUID_TEXT_LENGTH} 文字の UUID の形か判定する。
         *
         * @param text 判定する文字列
         * @return 16 進数の桁をハイフンで区切った形なら true
         */
        private static boolean isUuidText(@Nullable String text) {
            if (text == null || text.length() != UUID_TEXT_LENGTH) {
                return false;
            }
            return IntStream.range(0, UUID_TEXT_LENGTH).allMatch(i ->
                    HYPHEN_POSITIONS.contains(i) ? text.charAt(i) == '-' : HEX_DIGITS.indexOf(text.charAt(i)) >= 0);
        }
    }
}
