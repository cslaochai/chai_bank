package com.chaibank.loan.service;

import com.chaibank.common.BizException;
import com.chaibank.common.Enums;
import com.chaibank.loan.dto.RepaymentPlanDTO;
import com.chaibank.loan.entity.BankLoan;
import com.chaibank.loan.repository.BankLoanRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

/**
 * 还款计划试算：按借据的本金、年化利率、期数与还款方式，把每期本金利息摊出来。
 *
 * <p>金额全部用分，月利率 = 年化 ÷ 12 ÷ 100。利息按剩余本金逐期计算，末期把尾差并进本金，
 * 保证各期本金合计正好等于本金。计划是纯计算，不落库、不写流水。</p>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class RepaymentPlanService {

    private final BankLoanRepository loans;

    /** 借据的还款计划；method 传空则用借据上的方式，传了按传入方式试算。 */
    public RepaymentPlanDTO plan(String loanNo, String method) {
        BankLoan loan = loans.findByNo(loanNo);
        if (loan == null) {
            throw new BizException("借据不存在：" + loanNo);
        }
        Enums.RepayMethod repayMethod = parseMethod(method == null || method.isBlank() ? loan.getRepayMethod() : method);
        return build(loan, repayMethod);
    }

    /** 试算：不依赖借据，按传入参数算一份计划。 */
    public RepaymentPlanDTO simulate(String repayMethod, long principalMinor, BigDecimal annualRate,
                                     int termMonths, LocalDate drawdownDate) {
        if (principalMinor <= 0) {
            throw new BizException("本金必须大于 0");
        }
        if (termMonths <= 0 || termMonths > 360) {
            throw new BizException("期数需在 1 到 360 之间");
        }
        if (annualRate == null || annualRate.signum() < 0) {
            throw new BizException("年化利率不能为负");
        }
        BankLoan fake = new BankLoan();
        fake.setLoanNo("SIMULATE");
        fake.setAmountMinor(principalMinor);
        fake.setAnnualRate(annualRate);
        fake.setDrawdownDate(drawdownDate == null ? LocalDate.now() : drawdownDate);
        fake.setDueDate(fake.getDrawdownDate().plusMonths(termMonths));
        fake.setTermMonths(termMonths);
        fake.setRepaidMinor(0L);
        return build(fake, parseMethod(repayMethod));
    }

    /** 组装计划。 */
    private RepaymentPlanDTO build(BankLoan loan, Enums.RepayMethod method) {
        long principal = loan.getAmountMinor() == null ? 0L : loan.getAmountMinor();
        int n = loan.getTermMonths() == null || loan.getTermMonths() <= 0 ? 1 : loan.getTermMonths();
        BigDecimal annual = loan.getAnnualRate() == null ? BigDecimal.ZERO : loan.getAnnualRate();
        // 月利率，保留 12 位避免逐期误差累积
        BigDecimal monthRate = annual.divide(BigDecimal.valueOf(1200), 12, RoundingMode.HALF_UP);
        LocalDate start = loan.getDrawdownDate() == null ? LocalDate.now() : loan.getDrawdownDate();
        long repaid = loan.getRepaidMinor() == null ? 0L : loan.getRepaidMinor();

        long monthly = method == Enums.RepayMethod.EQUAL_INSTALLMENT ? monthlyInstallment(principal, monthRate, n) : 0L;
        long plainPrincipal = principal / n;
        long remain = principal;
        long accumulatedPrincipal = 0L;
        LocalDate today = LocalDate.now();
        List<RepaymentPlanDTO.Installment> list = new ArrayList<>(n);
        long totalInterest = 0L;

        for (int period = 1; period <= n; period++) {
            long interest = BigDecimal.valueOf(remain).multiply(monthRate).setScale(0, RoundingMode.HALF_UP).longValue();
            long principalPart;
            if (method == Enums.RepayMethod.EQUAL_INSTALLMENT) {
                // 末期的本金取剩余，尾差并进来
                principalPart = period == n ? remain : Math.min(monthly - interest, remain);
            } else if (method == Enums.RepayMethod.EQUAL_PRINCIPAL) {
                principalPart = period == n ? remain : Math.min(plainPrincipal, remain);
            } else {
                // 按月付息、到期还本
                principalPart = period == n ? remain : 0L;
            }
            principalPart = Math.max(0L, principalPart);
            remain -= principalPart;
            accumulatedPrincipal += principalPart;
            long total = principalPart + interest;
            totalInterest += interest;
            boolean paid = accumulatedPrincipal <= repaid;
            LocalDate due = start.plusMonths(period);
            list.add(new RepaymentPlanDTO.Installment(period, due, principalPart, interest, total, remain,
                    paid, !paid && due.isBefore(today)));
        }

        int paidPeriods = (int) list.stream().filter(RepaymentPlanDTO.Installment::paid).count();
        return new RepaymentPlanDTO(loan.getLoanNo(), method.name(), method.label(), principal, annual, n, start,
                loan.getDueDate(), totalInterest, principal + totalInterest, repaid, paidPeriods, list);
    }

    /**
     * 等额本息月供：P × i × (1+i)^n ÷ ((1+i)^n − 1)。
     *
     * <p>零利率退化为本金均摊。</p>
     */
    private long monthlyInstallment(long principal, BigDecimal monthRate, int n) {
        if (monthRate.signum() == 0) {
            return Math.round((double) principal / n);
        }
        double i = monthRate.doubleValue();
        double factor = Math.pow(1 + i, n);
        return Math.round(principal * i * factor / (factor - 1));
    }

    /** 方式代码转枚举，非法值报错。 */
    private Enums.RepayMethod parseMethod(String code) {
        try {
            return Enums.RepayMethod.valueOf(code);
        } catch (IllegalArgumentException | NullPointerException e) {
            throw new BizException("不支持的还款方式：" + code);
        }
    }
}