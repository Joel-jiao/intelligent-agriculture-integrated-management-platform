package com.joel.iaimpbackend.support;

import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.core.JsonToken;
import com.fasterxml.jackson.databind.DeserializationContext;
import com.fasterxml.jackson.databind.JsonDeserializer;
import com.fasterxml.jackson.databind.exc.InvalidFormatException;

import java.io.IOException;

/**
 * 严格整数反序列化：只接受 JSON 整数 token；小数 / 字符串 / 布尔一律报错
 * （由 {@code GlobalExceptionHandler} 把 {@code HttpMessageNotReadableException} 映射为 400）。
 *
 * <p>用于 {@code users.sessionTimeout}：Jackson 默认会把 {@code 12.5} 截断成 {@code 12}、
 * 把 {@code "15"} 解析成 {@code 15}，这里让实体绑定路径与 {@code /system/me} 的严格校验保持一致。
 */
public final class StrictIntegerDeserializer extends JsonDeserializer<Integer> {

    @Override
    public Integer deserialize(JsonParser parser, DeserializationContext context) throws IOException {
        JsonToken token = parser.currentToken();
        if (token == JsonToken.VALUE_NULL) {
            return null;
        }
        if (token != JsonToken.VALUE_NUMBER_INT) {
            throw InvalidFormatException.from(parser, "必须是整数（分钟）", parser.getText(), Integer.class);
        }
        long value = parser.getLongValue();
        if (value < Integer.MIN_VALUE || value > Integer.MAX_VALUE) {
            throw InvalidFormatException.from(parser, "超出整数范围", parser.getText(), Integer.class);
        }
        return (int) value;
    }
}
