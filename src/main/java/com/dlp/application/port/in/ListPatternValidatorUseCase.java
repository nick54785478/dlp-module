package com.dlp.application.port.in;

import com.dlp.application.shared.view.PatternValidatorSearchedView;

/**
 * 查詢目前系統已註冊之 L1 正則驗證器清單入站埠（Inbound Port / UseCase）。
 * <p>
 * 支援開放式外掛驗證器動態曝光：無論為系統內建或宿主專案透過 Spring DI 註冊之自訂驗證器，
 * 皆可由本 UseCase 即時檢索其代碼與參數設定說明，供前端或維運工具動態建構規則配置。
 */
public interface ListPatternValidatorUseCase {

    /**
     * 取得目前系統所有已註冊之可用驗證器清單。
     *
     * @return 可用驗證器清單投影視圖
     */
    PatternValidatorSearchedView execute();
}
