package com.chaibank.account.dto;

import java.time.LocalDate;

/**
 * 流水查询条件：账户页筛选、明细导出与汇总共用一份，避免三处各写一套判空。
 *
 * @param accountNo      账号，必填
 * @param from           起始日（含）
 * @param to             截止日（含）
 * @param direction      方向，CREDIT / DEBIT，空为全部
 * @param bizType        业务类型代码，空为全部
 * @param keyword        关键字，匹配对方户名、摘要、关联业务号、流水号
 * @param minAmountMinor 金额下限（分）
 * @param maxAmountMinor 金额上限（分）
 */
public record TxnQuery(String accountNo,
                       LocalDate from,
                       LocalDate to,
                       String direction,
                       String bizType,
                       String keyword,
                       Long minAmountMinor,
                       Long maxAmountMinor) {
}