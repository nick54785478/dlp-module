package com.dlp.infrastructure.engine.detection.pattern.validator.support;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * 驗證器動態參數（{@code validatorConfig}）型別安全解析輔助工具。
 * <p>
 * 統一將來自 JSON 反序列化之 {@code Map<String, Object>} 轉換為強型別數值、布林、字串與清單，
 * 並於型別不符或必填欄位缺失時拋出明確的 {@link IllegalArgumentException}（Fail-Fast）。
 */
public final class ValidatorConfigHelper {

    private ValidatorConfigHelper() {
    }

    /**
     * 讀取必填浮點數參數（接受 JSON 數值或可解析為數字之字串）。
     *
     * @param config 驗證器參數映射
     * @param key    參數鍵名
     * @return 解析後之 {@code double} 數值
     * @throws IllegalArgumentException 當欄位缺失或非合法數值時拋出
     */
    public static double requireDouble(Map<String, Object> config, String key) {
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

    /**
     * 讀取必填整數參數（拒絕小數與非數值型別）。
     *
     * @param config 驗證器參數映射
     * @param key    參數鍵名
     * @return 解析後之 {@code int} 整數
     * @throws IllegalArgumentException 當欄位缺失或非合法整數時拋出
     */
    public static int requireInt(Map<String, Object> config, String key) {
        Object val = config == null ? null : config.get(key);
        return toInt(val, key);
    }

    /**
     * 讀取選填整數參數，未提供或為 {@code null} 時回傳預設值。
     *
     * @param config       驗證器參數映射
     * @param key          參數鍵名
     * @param defaultValue 預設整數值
     * @return 解析後之整數或預設值
     */
    public static int optionalInt(Map<String, Object> config, String key, int defaultValue) {
        if (config == null || !config.containsKey(key) || config.get(key) == null) {
            return defaultValue;
        }
        return toInt(config.get(key), key);
    }

    /**
     * 讀取選填布林參數，未提供或為 {@code null} 時回傳預設值。
     *
     * @param config       驗證器參數映射
     * @param key          參數鍵名
     * @param defaultValue 預設布林值
     * @return 解析後之布林值或預設值
     * @throws IllegalArgumentException 當值既非布林也非字串時拋出
     */
    public static boolean optionalBoolean(Map<String, Object> config, String key, boolean defaultValue) {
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

    /**
     * 讀取選填字串參數（自動去除前後空白），未提供或為空白時回傳預設值。
     *
     * @param config       驗證器參數映射
     * @param key          參數鍵名
     * @param defaultValue 預設字串
     * @return 去除前後空白後之字串或預設值
     */
    public static String optionalString(Map<String, Object> config, String key, String defaultValue) {
        if (config == null || !config.containsKey(key) || config.get(key) == null) {
            return defaultValue;
        }
        String str = String.valueOf(config.get(key)).trim();
        return str.isEmpty() ? defaultValue : str;
    }

    /**
     * 讀取必填整數清單參數（例如 {@code weights: [6, 5, 4, 3, 2]}）。
     *
     * @param config 驗證器參數映射
     * @param key    參數鍵名
     * @return 解析後之整數清單
     * @throws IllegalArgumentException 當欄位非清單或元素包含非整數時拋出
     */
    public static List<Integer> requireIntList(Map<String, Object> config, String key) {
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

    /**
     * 讀取選填非空白字串清單參數（例如 {@code cidrs} 或 {@code allowedCountries}）。
     *
     * @param config 驗證器參數映射
     * @param key    參數鍵名
     * @return 解析並去空白後之字串清單；未提供時回傳空清單
     * @throws IllegalArgumentException 當欄位非清單或包含 {@code null}／空白元素時拋出
     */
    public static List<String> optionalStringList(Map<String, Object> config, String key) {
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

    /**
     * 將未知型別物件安全轉換為整數（嚴格拒絕小數與非整數浮點數）。
     */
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
