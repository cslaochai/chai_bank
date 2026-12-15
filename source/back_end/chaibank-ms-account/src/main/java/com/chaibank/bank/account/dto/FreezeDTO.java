package com.chaibank.account.dto;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;

/**
 * 冻结入参。
 *
 * @param accountNo   账号
 * @param freezeType  FULL 全额 / PARTIAL 部分 / STOP_PAY 止付
 * @param reasonCode  JUDICIAL / RISK / ANOMALY / CUSTOMER / ARREAR
 * @param reason      说明
 * @param amountMinor 部分冻结金额（分），其他类型传 0 或不传
 * @param operator    经办人登录名
 * @param expireDays  有效天数，空或 0 表示长期
 */
public record FreezeDTO(
        @NotBlank(message = "请选择账号") String accountNo,
        @NotBlank(message = "请选择冻结类型") String freezeType,
        @NotBlank(message = "请选择冻结原因") String reasonCode,
        String reason,
        @Min(value = 0, message = "冻结金额不能为负") Long amountMinor,
        @NotBlank(message = "请填写经办人") String operator,
        Integer expireDays) {
}