package com.chaibank.transfer.remit.dto;

import jakarta.validation.constraints.NotBlank;

/**
 * 收款人维护入参。
 *
 * @param payeeName      收款户名
 * @param payeeAccountNo 收款账号
 * @param payeeBank      收款开户行
 * @param payeeBankCode  收款行清算成员号或联行号
 * @param payeeType      PERSONAL / CORPORATE / INTERNAL
 * @param currency       币种，空取 CNY
 * @param orgNo          归属法人
 * @param remark         备注
 * @param operator       维护人
 */
public record PayeeDTO(
        @NotBlank(message = "请填写收款户名") String payeeName,
        @NotBlank(message = "请填写收款账号") String payeeAccountNo,
        String payeeBank,
        String payeeBankCode,
        String payeeType,
        String currency,
        String orgNo,
        String remark,
        String operator) {
}