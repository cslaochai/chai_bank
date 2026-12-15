package com.chaibank.acquiring.dto;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;

/**
 * 发起拒付的入参。
 *
 * @param authNo     原授权流水号
 * @param amountMinor 拒付金额（分），不得超过原授权金额
 * @param reasonCode 拒付原因码：13.1 / 13.2 / 13.3 / 13.6 / 13.7 / 12.6
 * @param reasonText 补充说明
 */
public record ChargebackDTO(
        @NotBlank(message = "请提供原授权号") String authNo,
        @Min(value = 1, message = "拒付金额必须大于 0") long amountMinor,
        @NotBlank(message = "请提供拒付原因码") String reasonCode,
        String reasonText) {
}