/**
 * 表現層：對外回應載體（Outbound Resources）套件。
 * <p>
 * 嚴格遵循 {@code N + Ved + Resource} 命名規範（例如 {@code TextInspectedResource}、
 * {@code PolicyCreatedResource}、{@code PolicyRetrievedResource}），僅作為純資料載體，
 * 禁止撰寫任何 {@code fromResult} 等轉換邏輯。
 */
package com.dlp.presentation.resource.out;
