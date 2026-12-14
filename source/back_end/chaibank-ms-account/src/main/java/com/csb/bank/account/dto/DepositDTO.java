package com.csb.bank.account.dto;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;

/**
 * 入账入参：卡组织清算入账、柜面入金都走这一个口子。
 *
 * @param accountNo        入账账号
 * @param amountMinor      金额（分）
 * @param currency         币种，空则取账户币种
 * @param refNo            关联业务号（清算批次号/回单号），同一账号同类型下幂等
 * @param bizType          业务类型，空默认 ACQUIRING_SETTLE
 * @param counterpartyName 对方户名
 * @param remark           摘要
 */
public record DepositDTO(
        @NotBlank(message = "请指定入账账号") String accountNo,
        @Min(value = 1, message = "入账金额必须大于 0") long amountMinor,
        String currency,
        @NotBlank(message = "请提供关联业务号，用于幂等") String refNo,
        String bizType,
        String counterpartyName,
        String remark) {
}