package com.chaibank.interest.service;

import com.chaibank.account.dto.DepositDTO;
import com.chaibank.account.entity.BankAccount;
import com.chaibank.account.repository.BankAccountRepository;
import com.chaibank.account.service.BankAccountService;
import com.chaibank.common.BizException;
import com.chaibank.common.Enums;
import com.chaibank.common.IdGen;
import com.chaibank.interest.entity.BankDemandRate;
import com.chaibank.interest.entity.BankInterestAccrual;
import com.chaibank.interest.repository.BankDemandRateRepository;
import com.chaibank.interest.repository.BankInterestAccrualRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * 活期计息：按日计提、累计后结息入账。
 *
 * <p>计提口径是「日终余额 × 年化 / 365」四舍五入到分，一天一条；结息时把该户所有
 * 已计提未入账的明细汇总成一笔流水打回账户，明细回写结息流水号。</p>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class InterestService {

    private final BankAccountRepository accounts;
    private final BankAccountService accountService;
    private final BankDemandRateRepository rates;
    private final BankInterestAccrualRepository accruals;
    private final com.chaibank.rate.service.AccountRateService accountRates;

    /** 计息天数基数。 */
    @Value("${chaibank.interest.days-of-year:365}")
    private int daysOfYear;

    /** 计提日允许回拨的最大天数，演示造数据用。 */
    @Value("${chaibank.interest.max-backfill-days:730}")
    private int maxBackfillDays;

    /** 计提：对指定日期的对客结算户逐个算利息，已计提的跳过。 */
    @Transactional
    public Map<String, Object> accrue(LocalDate bizDate, String operator) {
        LocalDate date = bizDate == null ? LocalDate.now() : bizDate;
        if (date.isAfter(LocalDate.now())) {
            throw new BizException("计提日不能晚于今天：" + date);
        }
        if (date.isBefore(LocalDate.now().minusDays(maxBackfillDays))) {
            throw new BizException("计提日超出可回拨范围（" + maxBackfillDays + " 天）：" + date);
        }

        List<BankAccount> targets = new ArrayList<>();
        for (BankAccount a : accounts.listAll()) {
            if (!Enums.AccountStatus.ACTIVE.name().equals(a.getStatus())) {
                continue;
            }
            if (a.getBalanceMinor() == null || a.getBalanceMinor() <= 0) {
                continue;
            }
            if (!takesInterest(a)) {
                continue;
            }
            targets.add(a);
        }

        int done = 0;
        int skipped = 0;
        long totalMinor = 0L;
        List<Map<String, Object>> details = new ArrayList<>();
        for (BankAccount a : targets) {
            if (accruals.find(a.getAccountNo(), date).isPresent()) {
                skipped++;
                continue;
            }
            // 先看账户协议，没协议才回币种挂牌
            Map<String, Object> price = accountRates.effectiveRate(a.getAccountNo(), date);
            Object rateObj = price.get("annualRate");
            if (rateObj == null) {
                skipped++;
                log.warn("账户无执行利率（协议与挂牌皆无），跳过：{} {}", a.getAccountNo(), a.getCurrency());
                continue;
            }
            BigDecimal annualRate = (BigDecimal) rateObj;
            long interest = calc(a.getBalanceMinor(), annualRate);
            BankInterestAccrual row = new BankInterestAccrual();
            row.setAccountNo(a.getAccountNo());
            row.setCurrency(a.getCurrency());
            row.setBizDate(date);
            row.setPrincipalMinor(a.getBalanceMinor());
            row.setAnnualRate(annualRate);
            row.setInterestMinor(interest);
            row.setStatus(Enums.AccrualStatus.ACCRUED.name());
            row.setCreatedAt(LocalDateTime.now());
            accruals.save(row);
            done++;
            totalMinor += interest;
            Map<String, Object> d = new HashMap<>();
            d.put("accountNo", a.getAccountNo());
            d.put("currency", a.getCurrency());
            d.put("interestMinor", interest);
            details.add(d);
        }

        log.info("活期计提 {} 完成：计提 {} 户，跳过 {} 户，合计 {} 分，经办 {}", date, done, skipped, totalMinor, operator);
        Map<String, Object> r = new HashMap<>();
        r.put("bizDate", date.toString());
        r.put("accrued", done);
        r.put("skipped", skipped);
        r.put("totalMinor", totalMinor);
        r.put("details", details);
        return r;
    }

    /** 结息：把该户未入账的计提利息汇总入账。 */
    @Transactional
    public Map<String, Object> settle(String accountNo, String operator) {
        BankAccount account = accountService.require(accountNo);
        if (Enums.AccountStatus.CLOSED.name().equals(account.getStatus())) {
            throw new BizException("账户已销户，不能结息：" + accountNo);
        }
        List<BankInterestAccrual> pending = accruals.listPending(accountNo);
        if (pending.isEmpty()) {
            throw new BizException("该账户没有待结息明细：" + accountNo);
        }
        long sum = pending.stream().mapToLong(BankInterestAccrual::getInterestMinor).sum();
        if (sum <= 0) {
            throw new BizException("待结息金额为零，本次不结息");
        }
        String settleNo = IdGen.next("INT");
        accountService.deposit(new DepositDTO(
                accountNo, sum, account.getCurrency(), settleNo,
                Enums.BizType.DEPOSIT_INTEREST.name(), null,
                "活期结息 " + pending.size() + " 天"));

        LocalDateTime now = LocalDateTime.now();
        for (BankInterestAccrual row : pending) {
            row.setStatus(Enums.AccrualStatus.SETTLED.name());
            row.setSettleNo(settleNo);
            row.setSettledAt(now);
            accruals.updateById(row);
        }
        log.info("活期结息 {} 金额 {} 分，覆盖 {} 天，经办 {}", accountNo, sum, pending.size(), operator);

        Map<String, Object> r = new HashMap<>();
        r.put("accountNo", accountNo);
        r.put("settleNo", settleNo);
        r.put("days", pending.size());
        r.put("interestMinor", sum);
        r.put("balanceAfterMinor", accountService.require(accountNo).getBalanceMinor());
        return r;
    }

    /** 批量结息：所有有待结息明细的账户各结一次。 */
    @Transactional
    public Map<String, Object> settleAll(String operator) {
        List<Map<String, Object>> rows = accruals.sumPending();
        int done = 0;
        int failed = 0;
        long total = 0L;
        List<String> errors = new ArrayList<>();
        for (Map<String, Object> row : rows) {
            String accountNo = String.valueOf(row.get("accountNo"));
            try {
                Map<String, Object> r = settle(accountNo, operator);
                done++;
                total += (Long) r.get("interestMinor");
            } catch (RuntimeException e) {
                failed++;
                errors.add(accountNo + "：" + e.getMessage());
                log.warn("批量结息失败 {}：{}", accountNo, e.getMessage());
            }
        }
        Map<String, Object> r = new HashMap<>();
        r.put("settled", done);
        r.put("failed", failed);
        r.put("totalMinor", total);
        r.put("errors", errors);
        return r;
    }

    /** 账户维度视图：余额、待结息、利率、最近计提日。 */
    public List<Map<String, Object>> accountView() {
        List<BankAccount> all = accounts.listAll();
        Map<String, Map<String, Object>> pendingByAccount = new HashMap<>();
        for (Map<String, Object> p : accruals.sumPending()) {
            pendingByAccount.put(String.valueOf(p.get("accountNo")), p);
        }
        List<Map<String, Object>> out = new ArrayList<>();
        for (BankAccount a : all) {
            Map<String, Object> p = pendingByAccount.get(a.getAccountNo());
            Map<String, Object> m = new HashMap<>();
            m.put("accountNo", a.getAccountNo());
            m.put("accountName", a.getAccountName());
            m.put("orgNo", a.getOrgNo());
            m.put("accountType", a.getAccountType());
            m.put("currency", a.getCurrency());
            m.put("status", a.getStatus());
            m.put("balanceMinor", a.getBalanceMinor());
            m.put("customerNo", a.getCustomerNo());
            m.put("pendingMinor", p == null ? 0L : p.get("pendingMinor"));
            m.put("pendingDays", p == null ? 0 : p.get("days"));
            Map<String, Object> price = accountRates.effectiveRate(a.getAccountNo(), LocalDate.now());
            m.put("annualRate", price.get("annualRate"));
            m.put("rateSource", price.get("source"));
            m.put("productCode", price.get("productCode"));
            m.put("takesInterest", takesInterest(a));
            out.add(m);
        }
        return out;
    }

    /** 概览：待结息合计、待结息账户数、各币种利率。 */
    public Map<String, Object> summary() {
        long pendingMinor = 0L;
        int pendingAccounts = 0;
        for (Map<String, Object> p : accruals.sumPending()) {
            pendingMinor += ((Number) p.get("pendingMinor")).longValue();
            pendingAccounts++;
        }
        List<BankInterestAccrual> settled = accruals.list();
        long settledMinor = 0L;
        for (BankInterestAccrual a : settled) {
            if (Enums.AccrualStatus.SETTLED.name().equals(a.getStatus())) {
                settledMinor += a.getInterestMinor();
            }
        }
        Map<String, Object> r = new HashMap<>();
        r.put("pendingMinor", pendingMinor);
        r.put("pendingAccounts", pendingAccounts);
        r.put("settledMinor", settledMinor);
        r.put("accrualCount", settled.size());
        r.put("rates", rates.listActive());
        r.put("daysOfYear", daysOfYear);
        return r;
    }

    /** 某账户的计提明细。 */
    public List<BankInterestAccrual> listAccrual(String accountNo, int limit) {
        return accruals.listByAccount(accountNo, limit);
    }

    /** 每日计提 + 结息，定时任务调用。 */
    public Map<String, Object> dailyRun() {
        Map<String, Object> acc = accrue(LocalDate.now(), "scheduler");
        Map<String, Object> set = settleAll("scheduler");
        Map<String, Object> r = new HashMap<>();
        r.put("accrual", acc);
        r.put("settle", set);
        return r;
    }

    /** 计息范围：对客结算户与备付金户计息，内部资金池与营运户不计。 */
    private boolean takesInterest(BankAccount a) {
        String type = a.getAccountType();
        return Enums.AccountType.CORPORATE_SETTLE.name().equals(type)
                || Enums.AccountType.PERSONAL_SETTLE.name().equals(type)
                || Enums.AccountType.PIA_CNY.name().equals(type)
                || Enums.AccountType.PIA_FX.name().equals(type)
                || Enums.AccountType.MERCHANT_SETTLE.name().equals(type);
    }

    /** 日利息 = 本金 × 年化 / 100 / 365，四舍五入到分。 */
    private long calc(long principalMinor, BigDecimal annualRate) {
        return BigDecimal.valueOf(principalMinor)
                .multiply(annualRate)
                .divide(BigDecimal.valueOf(100L * daysOfYear), 0, RoundingMode.HALF_UP)
                .longValue();
    }
}