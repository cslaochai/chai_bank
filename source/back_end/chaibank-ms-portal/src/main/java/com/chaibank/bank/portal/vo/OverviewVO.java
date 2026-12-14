package com.chaibank.portal.vo;

import com.chaibank.account.entity.BankAccount;

import java.util.List;

/**
 * 首页总览：账户余额、当日出入金、待处理出款、当日授权质量。
 *
 * @param accounts         账户列表
 * @param todayCreditMinor 当日收入合计（分，全部账户）
 * @param todayDebitMinor  当日支出合计（分）
 * @param pendingPayouts   待处理出款笔数
 * @param todayAuths       当日授权笔数
 * @param approvedAuths    当日批准笔数
 * @param threeDsAuths     当日触发 3DS 笔数
 */
public record OverviewVO(List<BankAccount> accounts, long todayCreditMinor, long todayDebitMinor,
                         long pendingPayouts, long todayAuths, long approvedAuths, long threeDsAuths) {
}