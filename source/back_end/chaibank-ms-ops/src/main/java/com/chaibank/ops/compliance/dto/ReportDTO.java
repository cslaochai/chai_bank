package com.chaibank.ops.compliance.dto;

/**
 * 人工登记可疑报送的入参。
 *
 * @param accountNo    本方账号
 * @param counterparty 对手方
 * @param amountMinor  金额（分）
 * @param currency     币种
 * @param refNo        关联单号，可为空
 * @param remark       可疑点描述
 */
public record ReportDTO(String accountNo, String counterparty, Long amountMinor, String currency,
                        String refNo, String remark) {
}