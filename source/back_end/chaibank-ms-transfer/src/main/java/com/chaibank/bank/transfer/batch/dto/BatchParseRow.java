package com.chaibank.transfer.batch.dto;

/**
 * 解析结果行：校验不通过的也返回，前端标红让客户改。
 *
 * @param rowNo          行号，从 1 起
 * @param raw            原始行
 * @param payeeName      收款户名
 * @param payeeAccountNo 收款账号
 * @param payeeBank      收款开户行
 * @param amountMinor    金额（分）
 * @param valid          是否通过校验
 * @param reason         不通过原因
 */
public record BatchParseRow(
        int rowNo,
        String raw,
        String payeeName,
        String payeeAccountNo,
        String payeeBank,
        long amountMinor,
        boolean valid,
        String reason) {
}