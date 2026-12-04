/**
 * 基礎設施層：出站適配器匯聚套件（Outbound Adapters）。
 * <p>
 * 作為所有基礎設施模組的對外出口，集中放置實作 {@code com.dlp.application.port.out}
 * 各項 {@code *Port} 介面的 {@code *Adapter} 類別，負責協調 {@code persistence}
 * 與 {@code engine}（及未來外部服務整合之 {@code external}）等子模組。
 */
package com.dlp.infrastructure.adapter;
