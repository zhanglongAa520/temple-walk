package com.yunshang.xunli.web;

import java.lang.reflect.Array;
import java.lang.reflect.RecordComponent;
import java.util.*;

/** Response-only JSON encoder. Requests use bounded URL-encoded forms. */
public final class Json {
    private Json() {}
    public static Map<String, Object> object(Object... pairs) {
        Map<String, Object> result = new LinkedHashMap<>();
        for (int i = 0; i < pairs.length; i += 2) result.put((String) pairs[i], pairs[i + 1]);
        return result;
    }
    public static String encode(Object value) {
        StringBuilder out = new StringBuilder();
        append(out, value);
        return out.toString();
    }
    private static void append(StringBuilder out, Object value) {
        if (value == null) { out.append("null"); return; }
        if (value instanceof String || value instanceof Enum<?>) { string(out, value.toString()); return; }
        if (value instanceof Boolean) { out.append(value); return; }
        if (value instanceof Number number) {
            out.append(Double.isFinite(number.doubleValue()) ? number : "null"); return;
        }
        if (value instanceof Map<?, ?> map) {
            out.append('{'); boolean first = true;
            for (var entry : map.entrySet()) {
                if (!first) out.append(','); first = false;
                string(out, entry.getKey().toString()); out.append(':'); append(out, entry.getValue());
            }
            out.append('}'); return;
        }
        if (value instanceof Iterable<?> list) {
            out.append('['); boolean first = true;
            for (Object item : list) { if (!first) out.append(','); first = false; append(out, item); }
            out.append(']'); return;
        }
        if (value.getClass().isArray()) {
            out.append('[');
            for (int i = 0; i < Array.getLength(value); i++) { if (i > 0) out.append(','); append(out, Array.get(value, i)); }
            out.append(']'); return;
        }
        if (value.getClass().isRecord()) {
            Map<String, Object> fields = new LinkedHashMap<>();
            try {
                for (RecordComponent c : value.getClass().getRecordComponents()) fields.put(c.getName(), c.getAccessor().invoke(value));
            } catch (ReflectiveOperationException e) { throw new IllegalStateException("Cannot encode response", e); }
            append(out, fields); return;
        }
        throw new IllegalArgumentException("Unsupported response type: " + value.getClass());
    }
    private static void string(StringBuilder out, String text) {
        out.append('"');
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            switch (c) {
                case '"' -> out.append("\\\"");
                case '\\' -> out.append("\\\\");
                case '\n' -> out.append("\\n");
                case '\r' -> out.append("\\r");
                case '\t' -> out.append("\\t");
                default -> { if (c < 32) out.append(String.format("\\u%04x", (int) c)); else out.append(c); }
            }
        }
        out.append('"');
    }
}
