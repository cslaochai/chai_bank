package com.chaibank.transfer.clearing.dto;

import java.time.LocalDate;

/**
 * 发一笔跨境客户汇款（pacs.008）的入参。
 *
 * @param senderNo        发起成员机构号（付款行）
 * @param receiverNo      接收成员机构号（收款行）
 * @param amountMinor     金额，单位分
 * @param currency        币种
 * @param debtorName      付款人名称
 * @param debtorAccount   付款账号
 * @param creditorName    收款人名称
 * @param creditorAccount 收款账号
 * @param valueDate       起息日，为空取当天
 * @param remark          附言
 */
public record ClearingMessageDTO(
        String senderNo,
        String receiverNo,
        Long amountMinor,
        String currency,
        String debtorName,
        String debtorAccount,
        String creditorName,
        String creditorAccount,
        LocalDate valueDate,
        String remark) {
}
