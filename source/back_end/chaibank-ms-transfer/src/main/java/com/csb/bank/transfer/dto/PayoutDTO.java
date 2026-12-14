package com.csb.bank.transfer.dto;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;

/**
 * 出款指令入参：指令号由付款方生成，银行按它幂等。
 *
 * @param payoutNo       出款指令号
 * @param payerAccountNo 付款账号（备付金户或结算资金池）
 * @param payeeName      收款户名
 * @param payeeAccountNo 收款账号
 * @param payeeBank      收款开户行
 * @param amountMinor    金额（分）
 * @param currency       币种，空则取付款账户币种
 * @param remark         附言
 */
public record PayoutDTO(
        @NotBlank(message = "请提供出款指令号") String payoutNo,
        @NotBlank(message = "请指定付款账号") String payerAccountNo,
        @NotBlank(message = "请填写收款户名") String payeeName,
        @NotBlank(message = "请填写收款账号") String payeeAccountNo,
        @NotBlank(message = "请填写收款开户行") String payeeBank,
        @Min(value = 1, message = "出款金额必须大于 0") long amountMinor,
        String currency,
        String remark) {
}