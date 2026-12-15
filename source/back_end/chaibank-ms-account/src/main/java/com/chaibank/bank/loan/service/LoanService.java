package com.chaibank.loan.service;

import com.chaibank.account.entity.BankAccount;
import com.chaibank.account.entity.BankTxn;
import com.chaibank.account.mapper.BankAccountMapper;
import com.chaibank.account.repository.BankTxnRepository;
import com.chaibank.account.service.BankAccountService;
import com.chaibank.common.BizException;
import com.chaibank.common.Enums;
import com.chaibank.common.IdGen;
import com.chaibank.customer.entity.BankCustomer;
import com.chaibank.customer.service.CustomerService;
import com.chaibank.loan.dto.LoanDTO;
import com.chaibank.loan.entity.BankCredit;
import com.chaibank.loan.entity.BankLoan;
import com.chaibank.loan.repository.BankCreditRepository;
import com.chaibank.loan.repository.BankLoanRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** 授信额度与流动资金贷款：提款占额度、还款释放，利息按实际天数。 */
@Service
@Slf4j
@RequiredArgsConstructor
public class LoanService {

    /** 一年按 365 天。 */
    private static final int DAYS_OF_YEAR = 365;

    private final BankAccountService accountService;
    private final BankAccountMapper accountMapper;
    private final BankTxnRepository txns;
    private final BankCreditRepository credits;
    private final BankLoanRepository loans;
    private final CustomerService customerService;

    /** 单笔放款下限（分）。 */
    @Value("${chaibank.loan.min-amount-minor:100000}")
    private long minAmountMinor;

    /** 单笔放款上限（分）。 */
    @Value("${chaibank.loan.max-amount-minor:200000000}")
    private long maxAmountMinor;

    /** 最长放款期限（天）。 */
    @Value("${chaibank.loan.max-term-days:365}")
    private int maxTermDays;

    /** 默认放款期限（天）。 */
    @Value("${chaibank.loan.default-term-days:90}")
    private int defaultTermDays;

    /** 默认归属法人。 */
    @Value("${chaibank.loan.default-org:CHB-CN}")
    private String defaultOrg;

    /** 授信列表。 */
    public List<BankCredit> creditList() {
        return credits.list();
    }

    /** 可用授信（生效且有剩余额度）。 */
    public List<BankCredit> usableCredits() {
        return credits.listUsable();
    }

    /** 借据列表。 */
    public List<BankLoan> loanList() {
        return loans.list();
    }

    /**
     * 开立授信额度。
     *
     * @param dto 入参
     * @return 授信
     */
    @Transactional
    public BankCredit openCredit(LoanDTO dto) {
        // 客户号优先：传了就以档案为准，名称从档案取，避免同名客户挂错户
        BankCustomer customer = null;
        if (StringUtils.hasText(dto.customerNo())) {
            customer = customerService.require(dto.customerNo());
            if (Enums.CustomerStatus.CLOSED.name().equals(customer.getStatus())) {
                throw new BizException("客户已销户，不能开立授信：" + customer.getCustomerNo());
            }
        }
        String customerName = customer != null ? customer.getCustomerName() : dto.customerName();
        if (customerName == null || customerName.isBlank()) {
            throw new BizException("客户名称不能为空");
        }
        if (dto.totalMinor() == null || dto.totalMinor() <= 0) {
            throw new BizException("授信总额必须大于 0");
        }
        if (dto.totalMinor() > maxAmountMinor) {
            throw new BizException("授信总额超过单户上限 " + money(maxAmountMinor) + " 元");
        }
        LocalDate expire = parseDate(dto.expireDate());
        if (expire == null) {
            expire = LocalDate.now().plusYears(1);
        }
        if (!expire.isAfter(LocalDate.now())) {
            throw new BizException("额度到期日必须晚于今天");
        }
        BigDecimal rate = dto.annualRate() == null ? new BigDecimal("3.85") : dto.annualRate();
        if (rate.compareTo(BigDecimal.ZERO) <= 0 || rate.compareTo(new BigDecimal("24")) > 0) {
            throw new BizException("执行利率超出合理区间：" + rate);
        }

        BankCredit c = new BankCredit();
        c.setCreditNo(IdGen.next("CR"));
        c.setCustomerNo(customer != null ? customer.getCustomerNo() : customerService.customerNoOf(customerName));
        c.setCustomerName(customerName);
        c.setOrgNo(dto.orgNo() == null || dto.orgNo().isBlank() ? defaultOrg : dto.orgNo());
        c.setCurrency("CNY");
        c.setTotalMinor(dto.totalMinor());
        c.setUsedMinor(0L);
        c.setAnnualRate(rate);
        c.setExpireDate(expire);
        c.setStatus(Enums.CreditStatus.ACTIVE.name());
        c.setOperator(dto.operator());
        c.setRemark(dto.remark());
        c.setCreatedAt(LocalDateTime.now());
        c.setUpdatedAt(LocalDateTime.now());
        credits.save(c);
        log.info("开立授信 {} 客户 {} 额度 {} 元", c.getCreditNo(), c.getCustomerName(), money(c.getTotalMinor()));
        return c;
    }

    /**
     * 冻结 / 恢复 / 关闭授信。
     *
     * @param creditNo 授信编号
     * @param status   目标状态
     * @return 授信
     */
    @Transactional
    public BankCredit changeCreditStatus(String creditNo, String status) {
        BankCredit c = requireCredit(creditNo);
        Enums.CreditStatus target;
        try {
            target = Enums.CreditStatus.valueOf(status);
        } catch (IllegalArgumentException e) {
            throw new BizException("未知的授信状态：" + status);
        }
        if (Enums.CreditStatus.CLOSED == target
                && c.getUsedMinor() != null && c.getUsedMinor() > 0) {
            throw new BizException("授信下仍有未结清借据，不能关闭：" + creditNo);
        }
        c.setStatus(target.name());
        c.setUpdatedAt(LocalDateTime.now());
        credits.save(c);
        return c;
    }

    /**
     * 提款放款：占用额度，资金进指定活期户。
     *
     * @param dto 入参
     * @return 借据
     */
    @Transactional
    public BankLoan drawdown(LoanDTO dto) {
        BankCredit c = requireCredit(dto.creditNo());
        if (Enums.CreditStatus.ACTIVE != Enums.CreditStatus.valueOf(c.getStatus())) {
            throw new BizException("授信当前状态不可提款：" + Enums.CreditStatus.valueOf(c.getStatus()).label());
        }
        if (c.getExpireDate().isBefore(LocalDate.now())) {
            throw new BizException("授信已过期：" + c.getCreditNo());
        }
        long amount = dto.amountMinor() == null ? 0L : dto.amountMinor();
        if (amount < minAmountMinor) {
            throw new BizException("低于单笔放款起点 " + money(minAmountMinor) + " 元");
        }
        if (amount > maxAmountMinor) {
            throw new BizException("超过单笔放款上限 " + money(maxAmountMinor) + " 元");
        }
        long free = c.getTotalMinor() - c.getUsedMinor();
        if (amount > free) {
            throw new BizException("可用额度不足，剩余 " + money(free) + " 元");
        }
        int days = dto.termDays() == null ? defaultTermDays : dto.termDays();
        if (days <= 0 || days > maxTermDays) {
            throw new BizException("放款期限需在 1 到 " + maxTermDays + " 天之间");
        }
        BankAccount account = accountService.require(dto.accountNo());
        if (!Enums.AccountStatus.ACTIVE.name().equals(account.getStatus())) {
            throw new BizException("入账账户当前不可用：" + dto.accountNo());
        }
        if (!c.getCurrency().equals(account.getCurrency())) {
            throw new BizException("入账账户币种与授信不一致：" + account.getCurrency());
        }

        accountMapper.addBalance(account.getAccountNo(), amount);
        writeTxn(account.getAccountNo(), Enums.Direction.CREDIT, amount,
                Enums.BizType.LOAN_DRAW.name(), "贷款放款 " + c.getCreditNo(), dto.remark());

        LocalDate today = LocalDate.now();
        BankLoan loan = new BankLoan();
        loan.setLoanNo(IdGen.next("LN"));
        loan.setCreditNo(c.getCreditNo());
        loan.setAccountNo(account.getAccountNo());
        loan.setAmountMinor(amount);
        loan.setAnnualRate(c.getAnnualRate());
        loan.setRepayMethod(Enums.RepayMethod.EQUAL_INSTALLMENT.name());
        loan.setTermMonths(Math.max(1, Math.round(days / 30f)));
        loan.setDrawdownDate(today);
        loan.setDueDate(today.plusDays(days));
        loan.setRepaidMinor(0L);
        loan.setPaidInterestMinor(0L);
        loan.setStatus(Enums.LoanStatus.ACTIVE.name());
        loan.setOperator(dto.operator());
        loan.setRemark(dto.remark());
        loan.setCreatedAt(LocalDateTime.now());
        loans.save(loan);

        credits.updateUsed(c.getCreditId(), c.getUsedMinor() + amount);
        log.info("放款 {} 本金 {} 元，到期 {}", loan.getLoanNo(), money(amount), loan.getDueDate());
        return loan;
    }

    /**
     * 还款：本金加利息一起从账户扣，额度释放。
     *
     * @param loanNo        借据号
     * @param interestMinor 利息（分），传 null 按放款日到今天实际天数算
     * @param operator      经办人
     * @param remark        备注
     * @return 借据
     */
    @Transactional
    public BankLoan repay(String loanNo, Long interestMinor, String operator, String remark) {
        BankLoan loan = requireLoan(loanNo);
        if (Enums.LoanStatus.REPAID.name().equals(loan.getStatus())) {
            throw new BizException("该借据已结清，无需重复还款：" + loanNo);
        }
        long principal = loan.getAmountMinor() - loan.getRepaidMinor();
        if (principal <= 0) {
            throw new BizException("没有待还本金：" + loanNo);
        }
        long interest = interestMinor == null
                ? interestOf(principal, loan.getAnnualRate(), loan.getDrawdownDate(), LocalDate.now())
                : interestMinor;
        if (interest < 0) {
            throw new BizException("利息不能为负数");
        }
        long total = principal + interest;
        BankAccount account = accountService.require(loan.getAccountNo());
        if (account.getAvailableMinor() < total) {
            throw new BizException("可用余额不足以还款，需 " + money(total) + " 元，可用 "
                    + money(account.getAvailableMinor()) + " 元");
        }
        int ok = accountMapper.debitIfEnough(account.getAccountNo(), total);
        if (ok == 0) {
            throw new BizException("扣款失败，可用余额不足：" + account.getAccountNo());
        }
        writeTxn(account.getAccountNo(), Enums.Direction.DEBIT, principal,
                Enums.BizType.LOAN_REPAY.name(), "归还本金 " + loanNo, remark);
        if (interest > 0) {
            writeTxn(account.getAccountNo(), Enums.Direction.DEBIT, interest,
                    Enums.BizType.LOAN_INTEREST.name(), "归还利息 " + loanNo, remark);
        }

        loan.setRepaidMinor(loan.getAmountMinor());
        loan.setPaidInterestMinor(loan.getPaidInterestMinor() + interest);
        loan.setStatus(Enums.LoanStatus.REPAID.name());
        loan.setRepaidAt(LocalDateTime.now());
        loan.setRemark(remark == null ? loan.getRemark() : remark);
        loans.save(loan);

        freeCredit(loan.getCreditNo(), loan.getAmountMinor());
        log.info("结清借据 {} 本金 {} 元 利息 {} 元", loanNo, money(principal), money(interest));
        return loan;
    }

    /**
     * 演示与验收专用：把放款日与到期日一起前移 N 天，用来造"已到期""该还利息"的借据。
     * 真实投产不会暴露这个口子。
     *
     * @param loanNo 借据号
     * @param days   前移天数
     * @return 借据
     */
    @Transactional
    public BankLoan backdate(String loanNo, int days) {
        if (days <= 0 || days > 720) {
            throw new BizException("回拨天数需在 1 到 720 之间");
        }
        BankLoan loan = requireLoan(loanNo);
        if (Enums.LoanStatus.REPAID.name().equals(loan.getStatus())) {
            throw new BizException("已结清的借据不用回拨：" + loanNo);
        }
        loan.setDrawdownDate(loan.getDrawdownDate().minusDays(days));
        loan.setDueDate(loan.getDueDate().minusDays(days));
        loans.save(loan);
        log.info("借据 {} 放款日与到期日各前移 {} 天：{} → {}", loanNo, days,
                loan.getDrawdownDate(), loan.getDueDate());
        return loan;
    }

    /**
     * 到期扫一遍：已过到期日仍未结清的转逾期。
     *
     * @return 本次转逾期的笔数
     */
    @Transactional
    public Map<String, Object> markOverdue() {
        List<BankLoan> due = loans.listDueBefore(LocalDate.now());
        int n = 0;
        for (BankLoan loan : due) {
            if (!Enums.LoanStatus.ACTIVE.name().equals(loan.getStatus())) {
                continue;
            }
            loan.setStatus(Enums.LoanStatus.OVERDUE.name());
            loans.save(loan);
            n++;
        }
        Map<String, Object> r = new HashMap<>();
        r.put("marked", n);
        return r;
    }

    /** 概览：在贷本金、可用额度、逾期、今日放款。 */
    public Map<String, Object> summary() {
        List<BankCredit> cs = credits.list();
        List<BankLoan> ls = loans.listAll();
        long totalCredit = 0;
        long usedCredit = 0;
        for (BankCredit c : cs) {
            if (Enums.CreditStatus.CLOSED.name().equals(c.getStatus())) {
                continue;
            }
            totalCredit += c.getTotalMinor();
            usedCredit += c.getUsedMinor();
        }
        long outstanding = 0;
        long overdue = 0;
        long drawnToday = 0;
        long interestTotal = 0;
        LocalDate today = LocalDate.now();
        for (BankLoan l : ls) {
            interestTotal += l.getPaidInterestMinor();
            if (Enums.LoanStatus.REPAID.name().equals(l.getStatus())) {
                continue;
            }
            outstanding += l.getAmountMinor() - l.getRepaidMinor();
            if (Enums.LoanStatus.OVERDUE.name().equals(l.getStatus())) {
                overdue += l.getAmountMinor() - l.getRepaidMinor();
            }
            if (today.equals(l.getDrawdownDate())) {
                drawnToday += l.getAmountMinor();
            }
        }
        Map<String, Object> r = new HashMap<>();
        r.put("creditTotalMinor", totalCredit);
        r.put("creditUsedMinor", usedCredit);
        r.put("creditFreeMinor", totalCredit - usedCredit);
        r.put("outstandingMinor", outstanding);
        r.put("overdueMinor", overdue);
        r.put("drawnTodayMinor", drawnToday);
        r.put("interestTotalMinor", interestTotal);
        r.put("creditCount", cs.size());
        r.put("loanCount", ls.size());
        return r;
    }

    /**
     * 利息：本金 × 年化 ÷ 100 × 天数 ÷ 365，四舍五入到分。
     *
     * @param principal 本金（分）
     * @param rate      年化利率（百分数）
     * @param from      起算日
     * @param to        截止日
     * @return 利息（分）
     */
    public long interestOf(long principal, BigDecimal rate, LocalDate from, LocalDate to) {
        long days = ChronoUnit.DAYS.between(from, to);
        if (days <= 0) {
            return 0L;
        }
        return BigDecimal.valueOf(principal)
                .multiply(rate)
                .multiply(BigDecimal.valueOf(days))
                .divide(BigDecimal.valueOf(100L * DAYS_OF_YEAR), 0, RoundingMode.HALF_UP)
                .longValue();
    }

    /** 释放额度。 */
    private void freeCredit(String creditNo, long amount) {
        BankCredit c = credits.findByNo(creditNo);
        if (c == null) {
            return;
        }
        long used = c.getUsedMinor() - amount;
        credits.updateUsed(c.getCreditId(), Math.max(used, 0L));
    }

    /** 取授信，不存在直接报错。 */
    private BankCredit requireCredit(String creditNo) {
        if (creditNo == null || creditNo.isBlank()) {
            throw new BizException("授信编号不能为空");
        }
        BankCredit c = credits.findByNo(creditNo);
        if (c == null) {
            throw new BizException("授信不存在：" + creditNo);
        }
        return c;
    }

    /** 取借据，不存在直接报错。 */
    private BankLoan requireLoan(String loanNo) {
        BankLoan loan = loans.findByNo(loanNo);
        if (loan == null) {
            throw new BizException("借据不存在：" + loanNo);
        }
        return loan;
    }

    /** 解析日期，空串给 null。 */
    private static LocalDate parseDate(String text) {
        if (text == null || text.isBlank()) {
            return null;
        }
        try {
            return LocalDate.parse(text.trim());
        } catch (RuntimeException e) {
            throw new BizException("日期格式应为 yyyy-MM-dd：" + text);
        }
    }

    /** 写一条账户流水。 */
    private void writeTxn(String accountNo, Enums.Direction direction, long amount,
                          String bizType, String counterparty, String remark) {
        BankAccount after = accountService.require(accountNo);
        BankTxn txn = new BankTxn();
        txn.setTxnNo(IdGen.next("BTX"));
        txn.setAccountNo(accountNo);
        txn.setDirection(direction.name());
        txn.setAmountMinor(amount);
        txn.setBalanceAfterMinor(after.getBalanceMinor());
        txn.setCurrency(after.getCurrency());
        txn.setBizType(bizType);
        txn.setCounterpartyName(counterparty);
        txn.setRemark(remark);
        txn.setOccurredAt(LocalDateTime.now());
        txn.setCreatedAt(LocalDateTime.now());
        txns.save(txn);
    }

    /** 分转元展示。 */
    private static String money(long minor) {
        return BigDecimal.valueOf(minor).movePointLeft(2).setScale(2, RoundingMode.HALF_UP).toPlainString();
    }
}
