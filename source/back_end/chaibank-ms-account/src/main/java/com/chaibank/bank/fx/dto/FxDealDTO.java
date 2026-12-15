package com.chaibank.fx.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;

/**
 * 结售汇下单入参。
 *
 * @param dealType     方向，SETTLE 结汇 / PURCHASE 购汇
 * @param pairCode     币对，空则取配置默认币对
 * @param fxAccountNo  外币账户，空则取配置默认外币户
 * @param cnyAccountNo 人民币账户，空则取配置默认人民币户
 * @param fxAmountMinor 外币金额（分）
 * @param operator     经办人
 * @param remark       备注
 */
public record FxDealDTO(
        @NotBlank(message = "请选择结汇或购汇") String dealType,
        String pairCode,
        String fxAccountNo,
        String cnyAccountNo,
        @NotNull(message = "请填写金额") @Positive(message = "金额必须大于 0") Long fxAmountMinor,
        @NotBlank(message = "缺少经办人") String operator,
        String remark) {
}