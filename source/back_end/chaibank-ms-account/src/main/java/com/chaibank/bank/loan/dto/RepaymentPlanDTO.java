package com.chaibank.loan.dto;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/**
 * 还款计划：整笔借据按期摊开，前端直接渲染成表。
 *
 * @param loanNo             借据号
 * @param repayMethod        还款方式代码，见 Enums.RepayMethod
 * @param repayMethodLabel   还款方式中文
 * @param principalMinor     本金（分）
 * @param annualRate         执行年化利率
 * @param termMonths         期数（月）
 * @param drawdownDate       放款日
 * @param dueDate            到期日
 * @param totalInterestMinor 利息合计（分）
 * @param totalRepayMinor    本息合计（分）
 * @param repaidPrincipalMinor 已还本金（分）
 * @param paidPeriods        已结清的期数
 * @param installments       逐期明细
 */
public record RepaymentPlanDTO(String loanNo,
                               String repayMethod,
                               String repayMethodLabel,
                               long principalMinor,
                               BigDecimal annualRate,
                               int termMonths,
                               LocalDate drawdownDate,
                               LocalDate dueDate,
                               long totalInterestMinor,
                               long totalRepayMinor,
                               long repaidPrincipalMinor,
                               int paidPeriods,
                               List<Installment> installments) {

    /**
     * 一期。
     *
     * @param period              期次，从 1 开始
     * @param dueDate             应还日
     * @param principalMinor      应还本金（分）
     * @param interestMinor       应还利息（分）
     * @param totalMinor          应还合计（分）
     * @param remainPrincipalMinor 本期还后剩余本金（分）
     * @param paid                是否已结清
     * @param overdue             是否已过应还日且未结清
     */
    public record Installment(int period,
                              LocalDate dueDate,
                              long principalMinor,
                              long interestMinor,
                              long totalMinor,
                              long remainPrincipalMinor,
                              boolean paid,
                              boolean overdue) {
    }
}