/**
 * 表現層：對外入口控制器（Presentation Controllers）套件。
 * <p>
 * 接收外部請求（如 REST API、檔案上傳端點），透過 {@code com.dlp.presentation.assembler}
 * 轉換為應用層 Command／Query 後呼叫 {@code *UseCase}，並將結果組裝為回應載體回傳。
 */
package com.dlp.presentation.controller;
