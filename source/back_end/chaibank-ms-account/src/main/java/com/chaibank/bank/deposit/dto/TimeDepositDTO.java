package com.chaibank.deposit.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;

/**
 * 定期开立入参。
 *
 * @param accountNo   资金来源活期户
 * @param amountMinor 本金（分）
 * @param termMonths  期限（月），须在售档位
 * @param operator    经办人
 * @param autoRenew   是否自动转存
 * @param remark      备注
 */
public record TimeDepositDTO(
        @NotBlank(message = "请选择资金来源账户") String accountNo,
        @NotNull(message = "请填写本金") @Positive(message = "本金必须大于 0") Long amountMinor,
        @NotNull(message = "请选择期限") Integer termMonths,
        @NotBlank(message = "缺少经办人") String operator,
        Boolean autoRenew,
        String remark) {
}