/**
 * 基礎設施層：本機核心技術引擎套件（Local Processing Engines）。
 * <p>
 * 集中收斂無外部網路相依的本機處理引擎，包含 {@code detection}（結構化規則與防誤報評分引擎）
 * 與 {@code masking}（無金鑰不可逆遮罩引擎）；後續 P1/P2 新增檔案擷取或詞典引擎時亦統一置於此處，
 * 並由 {@code com.dlp.infrastructure.adapter} 內的各出站適配器協調呼叫。
 */
package com.dlp.infrastructure.engine;
