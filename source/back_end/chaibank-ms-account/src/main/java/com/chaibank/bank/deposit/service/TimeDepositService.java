package com.chaibank.deposit.service;

import com.chaibank.account.entity.BankAccount;
import com.chaibank.account.entity.BankTxn;
import com.chaibank.account.mapper.BankAccountMapper;
import com.chaibank.account.repository.BankTxnRepository;
import com.chaibank.account.service.BankAccountService;
import com.chaibank.common.BizException;
import com.chaibank.common.Enums;
import com.chaibank.common.IdGen;
import com.chaibank.deposit.dto.TimeDepositDTO;
import com.chaibank.deposit.entity.BankDepositRate;
import com.chaibank.deposit.entity.BankTimeDeposit;
import com.chaibank.deposit.repository.BankDepositRateRepository;
import com.chaibank.deposit.repository.BankTimeDepositRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;

/**
 * 对公定期存款：开立从活期扣本金，到期连本带息回活期。
 *
 * <p>利率在开立时锁定，到期按约定期限计息；提前支取按活期利率、按实际天数计息。
 * 本金与利息分两条流水入账，账户流水能直接看出哪笔是本金、哪笔是利息。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class TimeDepositService {

    /** 年天数口径，利息按实际天数 / 365 计。 */
    private static final int DAYS_OF_YEAR = 365;

    private final BankAccountService accountService;
    private final BankAccountMapper accountMapper;
    private final BankTxnRepository txns;
    private final BankDepositRateRepository rates;
    private final BankTimeDepositRepository deposits;

    /** 在售利率档。 */
    public List<BankDepositRate> rates() {
        return rates.listEnabled();
    }

    /** 全部利率档（含停售）。 */
    public List<BankDepositRate> allRates() {
        return rates.listAll();
    }

    /** 存单列表。 */
    public List<BankTimeDeposit> list(String status, String accountNo, int limit) {
        return deposits.list(status, accountNo, limit);
    }

    /** 概览。 */
    public Map<String, Object> summary() {
        return deposits.summary();
    }

    /**
     * 开立定期存单：本金从活期户转出。
     *
     * @param dto 入参
     * @return 存单
     */
    @Transactional
    public BankTimeDeposit open(TimeDepositDTO dto) {
        BankDepositRate rate = rates.byTerm(dto.termMonths());
        if (rate == null) {
            throw new BizException("没有该期限的在售定期产品：" + dto.termMonths() + " 个月");
        }
        if (rate.getEnabled() == null || rate.getEnabled() != 1) {
            throw new BizException("该期限定期产品已停售：" + rate.getTermName());
        }
        if (dto.amountMinor() < rate.getMinAmountMinor()) {
            throw new BizException("低于起存金额：" + money(rate.getMinAmountMinor()) + " 元");
        }
        BankAccount account = accountService.require(dto.accountNo());
        if (!Enums.AccountStatus.ACTIVE.name().equals(account.getStatus())) {
            throw new BizException("账户当前不可用：" + dto.accountNo());
        }
        if (!"CNY".equals(account.getCurrency())) {
            throw new BizException("定期存款只支持人民币账户：" + dto.accountNo());
        }
        if (account.getAvailableMinor() < dto.amountMinor()) {
            throw new BizException("可用余额不足，可用 " + money(account.getAvailableMinor()) + " 元");
        }

        LocalDate today = LocalDate.now();
        LocalDate maturity = today.plusMonths(dto.termMonths());
        long interest = interestOf(dto.amountMinor(), rate.getAnnualRate(), today, maturity);

        int ok = accountMapper.debitIfEnough(account.getAccountNo(), dto.amountMinor());
        if (ok == 0) {
            throw new BizException("可用余额不足，转不出这笔定期：" + dto.accountNo());
        }
        writeTxn(account.getAccountNo(), Enums.Direction.DEBIT, dto.amountMinor(),
                Enums.BizType.TIME_DEPOSIT.name(), "定期存入 " + rate.getTermName(),
                dto.remark());

        BankTimeDeposit d = new BankTimeDeposit();
        d.setDepositNo(IdGen.next("TD"));
        d.setAccountNo(account.getAccountNo());
        d.setAmountMinor(dto.amountMinor());
        d.setTermMonths(dto.termMonths());
        d.setAnnualRate(rate.getAnnualRate());
        d.setInterestMinor(interest);
        d.setStartDate(today);
        d.setMaturityDate(maturity);
        d.setAutoRenew(Boolean.TRUE.equals(dto.autoRenew()) ? 1 : 0);
        d.setStatus(Enums.TimeDepositStatus.ACTIVE.name());
        d.setOperator(dto.operator());
        d.setPaidInterestMinor(0L);
        d.setRemark(dto.remark());
        d.setCreatedAt(LocalDateTime.now());
        deposits.save(d);
        log.info("定期开立 {} 本金 {} 分，期限 {} 月，利率 {}%，到期 {}",
                d.getDepositNo(), d.getAmountMinor(), d.getTermMonths(), d.getAnnualRate(), d.getMaturityDate());
        return d;
    }

    /**
     * 支取：到期按约定利率，未到期按活期利率并按实际天数计息。
     *
     * @param depositNo 存单编号
     * @param operator  经办人
     * @param remark    备注
     * @return 支取后的存单
     */
    @Transactional
    public BankTimeDeposit withdraw(String depositNo, String operator, String remark) {
        BankTimeDeposit d = deposits.findByNo(depositNo);
        if (d == null) {
            throw new BizException("存单不存在：" + depositNo);
        }
        if (Enums.TimeDepositStatus.WITHDRAWN.name().equals(d.getStatus())) {
            throw new BizException("该存单已支取：" + depositNo);
        }
        LocalDate today = LocalDate.now();
        boolean matured = !today.isBefore(d.getMaturityDate());
        long interest;
        if (matured) {
            interest = interestOf(d.getAmountMinor(), d.getAnnualRate(), d.getStartDate(), d.getMaturityDate());
        } else {
            BankDepositRate rate = rates.byTerm(d.getTermMonths());
            BigDecimal early = rate == null ? new BigDecimal("0.3000") : rate.getEarlyRate();
            interest = interestOf(d.getAmountMinor(), early, d.getStartDate(), today);
        }

        BankAccount account = accountService.require(d.getAccountNo());
        accountMapper.addBalance(account.getAccountNo(), d.getAmountMinor());
        writeTxn(account.getAccountNo(), Enums.Direction.CREDIT, d.getAmountMinor(),
                Enums.BizType.TIME_DEPOSIT_RETURN.name(),
                matured ? "定期到期支取" : "定期提前支取", remark);
        if (interest > 0) {
            accountMapper.addBalance(account.getAccountNo(), interest);
            writeTxn(account.getAccountNo(), Enums.Direction.CREDIT, interest,
                    Enums.BizType.DEPOSIT_INTEREST.name(),
                    matured ? "定期到期利息" : "定期提前支取利息", remark);
        }

        d.setStatus(Enums.TimeDepositStatus.WITHDRAWN.name());
        d.setWithdrawnBy(operator);
        d.setWithdrawnAt(LocalDateTime.now());
        d.setPaidInterestMinor(interest);
        d.setRemark(remark == null || remark.isBlank() ? d.getRemark() : remark);
        deposits.update(d);
        log.info("定期支取 {} {}，本金 {} 分，利息 {} 分",
                d.getDepositNo(), matured ? "到期" : "提前", d.getAmountMinor(), interest);
        return d;
    }

    /**
     * 到期处理：把到期的存单置 MATURED；约定了自动转存的直接续存并生成新存单。
     *
     * @return 本次处理笔数
     */
    @Transactional
    public int matureDue() {
        List<BankTimeDeposit> due = deposits.listDue(LocalDate.now());
        for (BankTimeDeposit d : due) {
            long interest = interestOf(d.getAmountMinor(), d.getAnnualRate(), d.getStartDate(), d.getMaturityDate());
            d.setInterestMinor(interest);
            if (d.getAutoRenew() != null && d.getAutoRenew() == 1) {
                // 自动转存：本金续存，利息当期结转入活期
                BankAccount account = accountService.require(d.getAccountNo());
                if (interest > 0) {
                    accountMapper.addBalance(account.getAccountNo(), interest);
                    writeTxn(account.getAccountNo(), Enums.Direction.CREDIT, interest,
                            Enums.BizType.DEPOSIT_INTEREST.name(), "自动转存结息", null);
                }
                d.setPaidInterestMinor(interest);
                d.setStatus(Enums.TimeDepositStatus.MATURED.name());
                deposits.update(d);

                LocalDate today = LocalDate.now();
                BankTimeDeposit renew = new BankTimeDeposit();
                renew.setDepositNo(IdGen.next("TD"));
                renew.setAccountNo(d.getAccountNo());
                renew.setAmountMinor(d.getAmountMinor());
                renew.setTermMonths(d.getTermMonths());
                renew.setAnnualRate(d.getAnnualRate());
                renew.setInterestMinor(0L);
                renew.setStartDate(today);
                renew.setMaturityDate(today.plusMonths(d.getTermMonths()));
                renew.setAutoRenew(1);
                renew.setStatus(Enums.TimeDepositStatus.ACTIVE.name());
                renew.setOperator("SYSTEM");
                renew.setPaidInterestMinor(0L);
                renew.setRemark("自动转存自 " + d.getDepositNo());
                renew.setCreatedAt(LocalDateTime.now());
                deposits.save(renew);
                log.info("定期到期自动转存 {} -> {}", d.getDepositNo(), renew.getDepositNo());
            } else {
                d.setStatus(Enums.TimeDepositStatus.MATURED.name());
                deposits.update(d);
                log.info("定期到期 {}", d.getDepositNo());
            }
        }
        return due.size();
    }

    /** 利息 = 本金 × 年化% / 100 × 天数 / 365，四舍五入到分。 */
    private long interestOf(long principalMinor, BigDecimal annualRate, LocalDate from, LocalDate to) {
        long days = ChronoUnit.DAYS.between(from, to);
        if (days <= 0) {
            return 0L;
        }
        return BigDecimal.valueOf(principalMinor)
                .multiply(annualRate)
                .multiply(BigDecimal.valueOf(days))
                .divide(BigDecimal.valueOf(100L * DAYS_OF_YEAR), 0, RoundingMode.HALF_UP)
                .longValueExact();
    }

    /**
     * 演示与验收专用：把存单的起存日、到期日一起往前推若干天，用来造「已到期」存单。
     *
     * <p>真实业务里不会走这个口子，只是为了不等到三个月后再验证到期支取。
     *
     * @param depositNo 存单编号
     * @param days      往前推的天数
     * @return 调整后的存单
     */
    @Transactional
    public BankTimeDeposit backdate(String depositNo, int days) {
        if (days <= 0) {
            throw new BizException("回拨天数必须大于 0");
        }
        BankTimeDeposit d = deposits.findByNo(depositNo);
        if (d == null) {
            throw new BizException("存单不存在：" + depositNo);
        }
        if (Enums.TimeDepositStatus.WITHDRAWN.name().equals(d.getStatus())) {
            throw new BizException("已支取的存单不能回拨：" + depositNo);
        }
        d.setStartDate(d.getStartDate().minusDays(days));
        d.setMaturityDate(d.getMaturityDate().minusDays(days));
        deposits.update(d);
        log.info("存单 {} 日期回拨 {} 天，到期日 {}", depositNo, days, d.getMaturityDate());
        return d;
    }

    /** 落一笔流水，余额取动账后的实际值。 */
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