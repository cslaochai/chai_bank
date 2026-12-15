package com.chaibank.loan.dto;

import java.math.BigDecimal;

/**
 * 授信 / 放款 / 还款入参。
 *
 * @param creditNo     授信编号（放款必填）
 * @param customerNo   客户号（开立授信时优先用它，可不传）
 * @param customerName 客户名称（没传客户号时按名称找档案）
 * @param orgNo        归属法人
 * @param totalMinor   授信总额（分）
 * @param annualRate   执行年化利率，不传取授信上的
 * @param expireDate   额度到期日，yyyy-MM-dd
 * @param accountNo    放款入账 / 还款扣款账户
 * @param amountMinor  放款本金 / 还款本金（分）
 * @param termDays     放款期限（天）
 * @param interestMinor 还款利息（分），不传按实际天数算
 * @param operator     经办人
 * @param remark       备注
 */
public record LoanDTO(
        String creditNo,
        String customerNo,
        String customerName,
        String orgNo,
        Long totalMinor,
        BigDecimal annualRate,
        String expireDate,
        String accountNo,
        Long amountMinor,
        Integer termDays,
        Long interestMinor,
        String operator,
        String remark) {
}
