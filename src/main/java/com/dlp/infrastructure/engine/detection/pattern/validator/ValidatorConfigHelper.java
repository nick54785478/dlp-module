package com.dlp.infrastructure.engine.detection.pattern.validator;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * 驗證器動態參數（{@code validatorConfig}）型別安全解析輔助工具（package-private）。
 */
final class ValidatorConfigHelper {

    private ValidatorConfigHelper() {
    }

    static double requireDouble(Map<String, Object> config, String key) {
        Object val = config == null ? null : config.get(key);
        if (val instanceof Number number) {
            return number.doubleValue();
        }
        if (val instanceof String str) {
            try {
                return Double.parseDouble(str.trim());
            } catch (NumberFormatException ex) {
                throw new IllegalArgumentException("validatorConfig." + key + " must be a valid number", ex);
            }
        }
        throw new IllegalArgumentException("validatorConfig." + key + " must be a number");
    }

    static int requireInt(Map<String, Object> config, String key) {
        Object val = config == null ? null : config.get(key);
        return toInt(val, key);
    }

    static int optionalInt(Map<String, Object> config, String key, int defaultValue) {
        if (config == null || !config.containsKey(key) || config.get(key) == null) {
            return defaultValue;
        }
        return toInt(config.get(key), key);
    }

    static boolean optionalBoolean(Map<String, Object> config, String key, boolean defaultValue) {
        if (config == null || !config.containsKey(key) || config.get(key) == null) {
            return defaultValue;
        }
        Object val = config.get(key);
        if (val instanceof Boolean bool) {
            return bool;
        }
        if (val instanceof String str) {
            return Boolean.parseBoolean(str.trim());
        }
        throw new IllegalArgumentException("validatorConfig." + key + " must be a boolean");
    }

    static String optionalString(Map<String, Object> config, String key, String defaultValue) {
        if (config == null || !config.containsKey(key) || config.get(key) == null) {
            return defaultValue;
        }
        String str = String.valueOf(config.get(key)).trim();
        return str.isEmpty() ? defaultValue : str;
    }

    static List<Integer> requireIntList(Map<String, Object> config, String key) {
        Object val = config == null ? null : config.get(key);
        if (!(val instanceof List<?> rawList)) {
            throw new IllegalArgumentException("validatorConfig." + key + " must be an integer list");
        }
        List<Integer> result = new ArrayList<>(rawList.size());
        for (Object item : rawList) {
            result.add(toInt(item, key + "[]"));
        }
        return result;
    }

    static List<String> optionalStringList(Map<String, Object> config, String key) {
        if (config == null || !config.containsKey(key) || config.get(key) == null) {
            return List.of();
        }
        Object val = config.get(key);
        if (!(val instanceof List<?> rawList)) {
            throw new IllegalArgumentException("validatorConfig." + key + " must be a string list");
        }
        List<String> result = new ArrayList<>(rawList.size());
        for (Object item : rawList) {
            if (item == null || String.valueOf(item).isBlank()) {
                throw new IllegalArgumentException("validatorConfig." + key + " must not contain blank items");
            }
            result.add(String.valueOf(item).trim());
        }
        return result;
    }

    private static int toInt(Object val, String key) {
        if (val instanceof Number number) {
            double d = number.doubleValue();
            if (Double.isNaN(d) || d != Math.rint(d)) {
                throw new IllegalArgumentException("validatorConfig." + key + " must be an integer");
            }
            return number.intValue();
        }
        if (val instanceof String str) {
            try {
                return Integer.parseInt(str.trim());
            } catch (NumberFormatException ex) {
                throw new IllegalArgumentException("validatorConfig." + key + " must be an integer", ex);
            }
        }
        throw new IllegalArgumentException("validatorConfig." + key + " must be an integer");
    }
}
