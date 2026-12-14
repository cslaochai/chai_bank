package com.chaibank.acquiring.dto;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;

/**
 * 发卡行授权请求：收单机构送进来，按 requestId 幂等。
 *
 * @param requestId    收单方流水号
 * @param cardNo       卡号（明文仅在本接口内部使用，落库前脱敏）
 * @param amountMinor  授权金额（分）
 * @param currency     币种
 * @param merchantName 商户名称
 * @param mcc          商户类别码
 * @param channel      受理渠道：ECOM / POS
 */
public record CardAuthDTO(
        @NotBlank(message = "请提供请求方流水号") String requestId,
        @NotBlank(message = "请提供卡号") String cardNo,
        @Min(value = 1, message = "授权金额必须大于 0") long amountMinor,
        @NotBlank(message = "请提供币种") String currency,
        String merchantName,
        String mcc,
        String channel) {
}