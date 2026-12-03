/**
 * 基礎設施層：外部 KMS／加密服務委派介接模組（External KMS Delegation）。
 * <p>
 * 負責與外部獨立 KMS 或加解密服務溝通以執行可逆加密或代幣化替換，
 * 由 {@code adapter} 適配至 {@code ExternalDataProtectorPort}；本模組不保存主金鑰。
 */
package com.dlp.infrastructure.kms;
