package com.chaibank.account.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.chaibank.account.entity.BankAccount;
import com.chaibank.account.entity.BankTxn;
import com.chaibank.account.repository.BankAccountRepository;
import com.chaibank.account.repository.BankTxnRepository;
import com.chaibank.common.BizException;
import com.chaibank.common.Enums;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;

/**
 * 账户限额：单笔限额与日累计限额。
 *
 * <p>出款、转账、批量代发在扣账前都过这里，超限直接拒，不落单、不动账。
 * 限额按账户币种记，两个值都为空表示不限；日累计按当日已发生的支出流水汇总，
 * 含手续费与冲正红字，口径与账户页汇总条一致。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class AccountLimitService {

    private final BankAccountRepository accounts;
    private final BankTxnRepository txns;

    /**
     * 校验一笔支出是否在限额内。
     *
     * @param accountNo   账号
     * @param amountMinor 本次支出金额（分）
     */
    public void checkDebit(String accountNo, long amountMinor) {
        BankAccount account = accounts.findByAccountNo(accountNo)
                .orElseThrow(() -> new BizException("账户不存在：" + accountNo));
        Long single = account.getSingleLimitMinor();
        if (single != null && amountMinor > single) {
            throw new BizException("超过单笔限额：" + yuan(single) + "，本次 " + yuan(amountMinor));
        }
        Long daily = account.getDailyLimitMinor();
        if (daily == null) {
            return;
        }
        long used = dailyDebitMinor(accountNo);
        if (used + amountMinor > daily) {
            throw new BizException("超过日累计限额：" + yuan(daily) + "，今日已发生 " + yuan(used)
                    + "，本次 " + yuan(amountMinor));
        }
    }

    /**
     * 批量代发校验：逐笔看单笔限额，整批合计看当日剩余额度。
     *
     * <p>批量是整批扣账，不能逐笔走 {@link #checkDebit}，否则日累计会重复累计本批。
     *
     * @param accountNo 账号
     * @param amounts   每行金额（分）
     */
    public void checkBatch(String accountNo, java.util.List<Long> amounts) {
        BankAccount account = accounts.findByAccountNo(accountNo)
                .orElseThrow(() -> new BizException("账户不存在：" + accountNo));
        Long single = account.getSingleLimitMinor();
        if (single != null) {
            for (int i = 0; i < amounts.size(); i++) {
                Long a = amounts.get(i);
                if (a != null && a > single) {
                    throw new BizException("第 " + (i + 1) + " 行超过单笔限额：" + yuan(single) + "，本行 " + yuan(a));
                }
            }
        }
        Long daily = account.getDailyLimitMinor();
        if (daily == null) {
            return;
        }
        long total = 0L;
        for (Long a : amounts) {
            total += a == null ? 0L : a;
        }
        long used = dailyDebitMinor(accountNo);
        if (used + total > daily) {
            throw new BizException("超过日累计限额：" + yuan(daily) + "，今日已发生 " + yuan(used)
                    + "，本批 " + yuan(total));
        }
    }

    /** 当日已发生支出合计（分）。 */
    public long dailyDebitMinor(String accountNo) {
        LocalDate today = LocalDate.now();
        long sum = 0L;
        for (BankTxn t : txns.listOfDay(accountNo, today)) {
            if (Enums.Direction.DEBIT.name().equals(t.getDirection())) {
                sum += t.getAmountMinor() == null ? 0L : t.getAmountMinor();
            }
        }
        return sum;
    }

    /** 今日剩余可用额度（分），未设日限额返回 null。 */
    public Long dailyRemaining(String accountNo) {
        BankAccount account = accounts.findByAccountNo(accountNo)
                .orElseThrow(() -> new BizException("账户不存在：" + accountNo));
        if (account.getDailyLimitMinor() == null) {
            return null;
        }
        return Math.max(0L, account.getDailyLimitMinor() - dailyDebitMinor(accountNo));
    }

    /**
     * 维护限额，传 null 表示取消该维度限制。
     *
     * @param accountNo   账号
     * @param singleMinor 单笔限额（分）
     * @param dailyMinor  日累计限额（分）
     * @return 更新后的账户
     */
    @Transactional
    public BankAccount updateLimits(String accountNo, Long singleMinor, Long dailyMinor) {
        BankAccount account = accounts.findByAccountNo(accountNo)
                .orElseThrow(() -> new BizException("账户不存在：" + accountNo));
        if (singleMinor != null && singleMinor <= 0) {
            throw new BizException("单笔限额必须大于零，取消限制请清空");
        }
        if (dailyMinor != null && dailyMinor <= 0) {
            throw new BizException("日累计限额必须大于零，取消限制请清空");
        }
        if (singleMinor != null && dailyMinor != null && singleMinor > dailyMinor) {
            throw new BizException("单笔限额不能大于日累计限额");
        }
        // 用 UpdateWrapper 显式 set：MyBatis Plus 默认忽略 null 字段，改 updateById 清不掉限额
        accounts.update(Wrappers.<BankAccount>lambdaUpdate()
                .eq(BankAccount::getAccountNo, accountNo)
                .set(BankAccount::getSingleLimitMinor, singleMinor)
                .set(BankAccount::getDailyLimitMinor, dailyMinor));
        account.setSingleLimitMinor(singleMinor);
        account.setDailyLimitMinor(dailyMinor);
        log.info("限额已更新 账户={} 单笔={} 日累计={}", accountNo, singleMinor, dailyMinor);
        return account;
    }

    /** 清空限额。 */
    @Transactional
    public BankAccount clearLimits(String accountNo) {
        return updateLimits(accountNo, null, null);
    }

    /** 账户是否设了任一限额，列表页据此标角标。 */
    public boolean hasLimit(BankAccount account) {
        return account.getSingleLimitMinor() != null || account.getDailyLimitMinor() != null;
    }

    /** 按账号取账户，供页面弹框回填。 */
    public BankAccount limitsOf(String accountNo) {
        return accounts.getOne(Wrappers.<BankAccount>lambdaQuery().eq(BankAccount::getAccountNo, accountNo));
    }

    /** 分转元，错误提示里给人看。 */
    private String yuan(long minor) {
        return String.format("%.2f", minor / 100.0);
    }
}