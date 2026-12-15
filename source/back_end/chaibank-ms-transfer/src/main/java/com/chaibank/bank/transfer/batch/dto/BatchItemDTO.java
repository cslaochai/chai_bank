package com.chaibank.transfer.batch.dto;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;

/**
 * 批发明细入参：一行一个收款人。
 *
 * @param payeeName      收款户名
 * @param payeeAccountNo 收款账号
 * @param payeeBank      收款开户行
 * @param payeeBankCode  收款行清算成员号，空则按类型取默认
 * @param amountMinor    金额（分）
 */
public record BatchItemDTO(
        @NotBlank(message = "第 N 行收款户名不能为空") String payeeName,
        @NotBlank(message = "第 N 行收款账号不能为空") String payeeAccountNo,
        String payeeBank,
        String payeeBankCode,
        @Min(value = 1, message = "第 N 行金额必须大于 0") long amountMinor) {
}