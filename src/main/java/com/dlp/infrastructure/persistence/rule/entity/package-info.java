/**
 * 基礎設施層：防護策略規則明細持久化實體（Policy Rule Persistence Entity）套件。
 * <p>
 * 存放細粒度偵測規則與上下文加權參數之持久化實體（{@code PolicyRuleEntity}），
 * 以 {@code policyId} 欄位邏輯關聯防護策略主表，不採 ORM 物件關聯綁定。
 */
package com.dlp.infrastructure.persistence.rule.entity;
