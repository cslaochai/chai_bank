package com.chaibank.acquiring.dto;

import jakarta.validation.constraints.Min;

/**
 * 请款请求：从预授权里扣实际结算金额，可不传金额，默认请全额剩余。
 *
 * @param amountMinor 本次请款金额（分），空或 0 表示请剩余全额
 */
public record CaptureDTO(@Min(value = 0, message = "请款金额不能为负") Long amountMinor) {
}