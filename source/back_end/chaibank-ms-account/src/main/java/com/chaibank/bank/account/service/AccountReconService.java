package com.chaibank.account.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.chaibank.account.entity.BankAccount;
import com.chaibank.account.entity.BankLedgerEntry;
import com.chaibank.account.entity.BankTxn;
import com.chaibank.account.mapper.BankLedgerMapper;
import com.chaibank.account.repository.BankAccountRepository;
import com.chaibank.account.repository.BankTxnRepository;
import com.chaibank.common.BizException;
import com.chaibank.common.Enums;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.HashSet;

/**
 * 账户对账：把账户余额、流水、分录三方对拍，给出差异而不是只报「一致」。
 *
 * <p>三条线：期初余额 + 期间净额 == 账面期末；逐笔 balanceAfter 必须首尾相接；
 * 每笔流水应落两条分录（借贷各一），笔数与金额都要对得上。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class AccountReconService {

    private final BankAccountRepository accounts;
    private final BankTxnRepository txns;
    private final BankLedgerMapper ledgerMapper;

    /**
     * 区间对账。
     *
     * @param accountNo 账号
     * @param from      起始日（含）
     * @param to        截止日（含）
     * @return 差异汇总
     */
    public Map<String, Object> reconcile(String accountNo, LocalDate from, LocalDate to) {
        BankAccount account = accounts.findByAccountNo(accountNo)
                .orElseThrow(() -> new BizException("账户不存在：" + accountNo));
        if (from.isAfter(to)) {
            throw new BizException("起始日不能晚于截止日");
        }

        Long beforeRaw = txns.lastBalanceBefore(accountNo, from);
        long opening = beforeRaw == null ? 0L : beforeRaw;
        List<BankTxn> rows = txns.listBetween(accountNo, from, to);

        long credit = 0L;
        long debit = 0L;
        long amountSum = 0L;
        long expect = opening;
        int broken = 0;
        List<Map<String, Object>> breaks = new ArrayList<>();
        for (BankTxn t : rows) {
            long amt = t.getAmountMinor() == null ? 0L : t.getAmountMinor();
            boolean isCredit = Enums.Direction.CREDIT.name().equals(t.getDirection());
            if (isCredit) {
                credit += amt;
                expect += amt;
            } else {
                debit += amt;
                expect -= amt;
            }
            amountSum += amt;
            long after = t.getBalanceAfterMinor() == null ? 0L : t.getBalanceAfterMinor();
            if (after != expect) {
                broken++;
                if (breaks.size() < 5) {
                    Map<String, Object> b = new LinkedHashMap<>();
                    b.put("txnNo", t.getTxnNo());
                    b.put("occurredAt", t.getOccurredAt());
                    b.put("direction", t.getDirection());
                    b.put("amountMinor", amt);
                    b.put("balanceAfterMinor", after);
                    b.put("expectedMinor", expect);
                    breaks.add(b);
                }
                // 以实际落库余额为准继续往下推，避免一处断裂后全段误报
                expect = after;
            }
        }

        long closing = account.getBalanceMinor() == null ? 0L : account.getBalanceMinor();
        long closingByFlow = expect;
        // 账面余额是当下的，只有对到今天才谈得上差额；历史区间只看流水账与分录
        Long balanceDiff = to.isBefore(LocalDate.now()) ? null : closing - closingByFlow;

        List<BankLedgerEntry> entries = ledgerMapper.selectList(Wrappers.<BankLedgerEntry>lambdaQuery()
                .eq(BankLedgerEntry::getAccountNo, accountNo)
                .ge(BankLedgerEntry::getOccurredAt, from.atStartOfDay())
                .lt(BankLedgerEntry::getOccurredAt, to.plusDays(1).atStartOfDay()));
        long entrySum = 0L;
        for (BankLedgerEntry e : entries) {
            entrySum += e.getAmountMinor() == null ? 0L : e.getAmountMinor();
        }
        // 分录由日终批量补记，只有已经记过账的流水才要求分录覆盖，未记账的单独报数，不算差异
        Set<String> booked = new HashSet<>();
        for (BankLedgerEntry e : entries) {
            if (e.getTxnNo() != null) {
                booked.add(e.getTxnNo());
            }
        }
        long bookedTxn = 0L;
        long bookedAmount = 0L;
        for (BankTxn t : rows) {
            if (booked.contains(t.getTxnNo())) {
                bookedTxn++;
                bookedAmount += t.getAmountMinor() == null ? 0L : t.getAmountMinor();
            }
        }
        long expectEntryCount = bookedTxn * 2L;
        long entryCountDiff = entries.size() - expectEntryCount;
        long entryAmountDiff = entrySum - bookedAmount * 2L;

        Map<String, Object> r = new LinkedHashMap<>();
        r.put("accountNo", account.getAccountNo());
        r.put("accountName", account.getAccountName());
        r.put("currency", account.getCurrency());
        r.put("from", from);
        r.put("to", to);
        r.put("openingMinor", opening);
        r.put("creditMinor", credit);
        r.put("debitMinor", debit);
        r.put("netMinor", credit - debit);
        r.put("closingMinor", closing);
        r.put("closingByFlowMinor", closingByFlow);
        r.put("balanceDiffMinor", balanceDiff);
        r.put("txnCount", rows.size());
        r.put("breakCount", broken);
        r.put("breaks", breaks);
        r.put("entryCount", entries.size());
        r.put("expectEntryCount", expectEntryCount);
        r.put("entryCountDiff", entryCountDiff);
        r.put("entryAmountDiffMinor", entryAmountDiff);
        r.put("bookedTxnCount", bookedTxn);
        r.put("pendingEntryCount", rows.size() - bookedTxn);
        r.put("balanced", (balanceDiff == null || balanceDiff == 0L)
                && broken == 0 && entryCountDiff == 0L && entryAmountDiff == 0L);
        return r;
    }

    /** 全行账户对账概览：跑一遍所有账户区间对账，只回不一致的。 */
    public Map<String, Object> overview(LocalDate from, LocalDate to) {
        List<Map<String, Object>> bad = new ArrayList<>();
        List<BankAccount> all = accounts.list();
        for (BankAccount a : all) {
            Map<String, Object> one = reconcile(a.getAccountNo(), from, to);
            if (!Boolean.TRUE.equals(one.get("balanced"))) {
                bad.add(one);
            }
        }
        Map<String, Object> r = new LinkedHashMap<>();
        r.put("from", from);
        r.put("to", to);
        r.put("accountCount", all.size());
        r.put("mismatchCount", bad.size());
        r.put("rows", bad);
        return r;
    }
}