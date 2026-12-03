/**
 * 應用層服務（Inbound Adapters：ApplicationService / CommandService / QueryService）套件。
 * <p>
 * 實作 {@code com.dlp.application.port.in} 中的各項 {@code *UseCase} 介面，
 * 負責流程編排、風險評分彙整、策略處置決策並協調 {@code com.dlp.application.port.out} 出站埠。
 */
package com.dlp.application.service;
