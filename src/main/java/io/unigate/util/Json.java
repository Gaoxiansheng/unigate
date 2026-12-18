package io.unigate.util;

import java.util.Map;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;

/** Jackson 静态工具，避免各处重复注入。 */
public final class Json {
    private static final ObjectMapper M = new ObjectMapper().registerModule(new JavaTimeModule());

    private Json() {}

    public static ObjectMapper mapper() {
        return M;
    }

    public static String str(Object o) {
        if (o == null) return null;
        try {
            return M.writeValueAsString(o);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("序列化失败", e);
        }
    }

    public static JsonNode parse(String s) {
        if (s == null || s.isBlank()) return null;
        try {
            return M.readTree(s);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("JSON 解析失败: " + e.getMessage(), e);
        }
    }

    public static <T> T read(String s, Class<T> type) {
        try {
            return M.readValue(s, type);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("JSON 解析失败: " + e.getMessage(), e);
        }
    }

    public static <T> T read(String s, TypeReference<T> ref) {
        try {
            return M.readValue(s, ref);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("JSON 解析失败: " + e.getMessage(), e);
        }
    }

    @SuppressWarnings("unchecked")
    public static Map<String, Object> toMap(Object o) {
        return M.convertValue(o, new TypeReference<Map<String, Object>>() {});
    }
}
