package com.chaibank.ops.ticket.dto;

/**
 * 创建工单入参。
 *
 * @param category    类别
 * @param sourceRef   来源单据号
 * @param title       标题
 * @param detail      描述
 * @param amountMinor 金额（分）
 * @param currency    币种
 * @param orgNo       法人
 * @param priority    优先级
 */
public record TicketDTO(
        String category,
        String sourceRef,
        String title,
        String detail,
        Long amountMinor,
        String currency,
        String orgNo,
        String priority) {
}