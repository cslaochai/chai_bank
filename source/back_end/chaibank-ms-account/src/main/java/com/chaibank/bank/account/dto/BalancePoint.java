package com.chaibank.account.dto;

/**
 * 账户余额走势上的一个点：某日末笔流水的记账后余额。
 *
 * @param date         日期，yyyy-MM-dd
 * @param closingMinor 当日日终余额（分）；当日无流水沿用前一日
 * @param txnCount     当日流水笔数
 */
public record BalancePoint(String date, long closingMinor, int txnCount) {
}