/**
 * 表現層：對外請求載體（Inbound Resources）套件。
 * <p>
 * 嚴格遵循 {@code V + N + Resource} 命名規範（例如 {@code InspectTextResource}、
 * {@code CreatePolicyResource}），僅作為純資料載體，禁止撰寫任何 {@code toCommand} 等轉換邏輯。
 */
package com.dlp.presentation.resource.in;
