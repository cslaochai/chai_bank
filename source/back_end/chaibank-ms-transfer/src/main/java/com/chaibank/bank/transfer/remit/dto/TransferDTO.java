package com.chaibank.transfer.remit.dto;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;

/**
 * 转账录入入参：指令号可由前端生成，也可留空由系统生成；重复提交按幂等返回。
 *
 * @param transferNo     转账指令号，可空
 * @param payerAccountNo 付款账号
 * @param transferType   类型 INTERNAL / DOMESTIC / OVERSEAS
 * @param payeeName      收款户名
 * @param payeeAccountNo 收款账号
 * @param payeeBank      收款开户行，行内可空
 * @param payeeBankCode  收款行清算成员号，空则用默认收款行
 * @param amountMinor    金额（分）
 * @param currency       币种，空则取付款账户币种
 * @param purpose        附言/用途
 * @param maker          录入人
 * @param remark         备注
 */
public record TransferDTO(
        String transferNo,
        @NotBlank(message = "请指定付款账号") String payerAccountNo,
        @NotBlank(message = "请选择转账类型") String transferType,
        @NotBlank(message = "请填写收款户名") String payeeName,
        @NotBlank(message = "请填写收款账号") String payeeAccountNo,
        String payeeBank,
        String payeeBankCode,
        @Min(value = 1, message = "转账金额必须大于 0") long amountMinor,
        String currency,
        String purpose,
        @NotBlank(message = "请提供录入人") String maker,
        String remark) {
}