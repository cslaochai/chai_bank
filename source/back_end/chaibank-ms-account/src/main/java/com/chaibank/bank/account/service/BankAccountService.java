package com.chaibank.account.service;

import com.baomidou.mybatisplus.core.metadata.IPage;
import com.chaibank.account.dto.BalancePoint;
import com.chaibank.account.dto.DepositDTO;
import com.chaibank.account.dto.TxnQuery;
import com.chaibank.account.entity.BankAccount;
import com.chaibank.account.entity.BankTxn;
import com.chaibank.account.mapper.BankAccountMapper;
import com.chaibank.account.mapper.BankTxnMapper;
import com.chaibank.account.repository.BankAccountRepository;
import com.chaibank.account.repository.BankTxnRepository;
import com.chaibank.common.BizException;
import com.chaibank.common.Enums;
import com.chaibank.common.IdGen;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Map;

/** 账户域：余额、流水、入账（清算入账与柜面入金共用）。 */
@Slf4j
@Service
@RequiredArgsConstructor
public class BankAccountService {

    private final BankAccountRepository accounts;
    private final BankTxnRepository txns;
    private final BankAccountMapper accountMapper;
    private final BankTxnMapper txnMapper;

    /** 账户列表。 */
    public List<BankAccount> listAccounts() {
        return accounts.listAll();
    }

    /** 按法人过滤的账户列表，orgNo 为空则返回全部。 */
    public List<BankAccount> listAccounts(String orgNo) {
        if (orgNo == null || orgNo.isBlank()) {
            return accounts.listAll();
        }
        return accounts.listByOrg(orgNo);
    }

    /** 取账户，不存在直接报错。 */
    public BankAccount require(String accountNo) {
        return accounts.findByAccountNo(accountNo)
                .orElseThrow(() -> new BizException("账户不存在：" + accountNo));
    }

    /** 分页流水。 */
    public IPage<BankTxn> pageTxns(String accountNo, LocalDate from, LocalDate to, int page, int size) {
        return txns.page(accountNo, from, to, page, size);
    }

    /** 带筛选的分页流水。 */
    public IPage<BankTxn> pageTxns(TxnQuery query, int page, int size) {
        require(query.accountNo());
        return txns.page(query, page, size);
    }

    /** 筛选结果合计：笔数、收入、支出、净额。 */
    public Map<String, Object> summaryTxns(TxnQuery query) {
        require(query.accountNo());
        return txns.summary(query);
    }

    /** 导出用明细，最多 limit 条。 */
    public List<BankTxn> exportTxns(TxnQuery query, int limit) {
        require(query.accountNo());
        return txns.listForExport(query, limit);
    }

    /**
     * 近 N 日余额走势：按日取当天最后一笔流水的记账后余额。
     *
     * <p>当日没有动账就沿用上一日，保证曲线上每天都有一个点，
     * 不会因为周末没交易就断线。区间起点前没有流水时，沿用账户期初（0）。
     *
     * @param accountNo 账号
     * @param days      天数，含今天，限制 1–90
     * @return 按日期正序的走势点
     */
    public List<BalancePoint> balanceTrend(String accountNo, int days) {
        require(accountNo);
        int n = Math.max(1, Math.min(days, 90));
        LocalDate today = LocalDate.now();
        LocalDate from = today.minusDays(n - 1L);
        long base = txns.lastBalanceBefore(accountNo, from);
        Map<LocalDate, long[]> daily = new HashMap<>();
        for (BankTxn t : txns.listBetween(accountNo, from, today)) {
            LocalDate d = t.getOccurredAt().toLocalDate();
            long[] cell = daily.computeIfAbsent(d, k -> new long[]{base, 0});
            cell[0] = t.getBalanceAfterMinor();
            cell[1]++;
        }
        List<BalancePoint> out = new ArrayList<>(n);
        long carry = base;
        for (LocalDate d = from; !d.isAfter(today); d = d.plusDays(1)) {
            long[] cell = daily.get(d);
            if (cell != null) {
                carry = cell[0];
                out.add(new BalancePoint(d.toString(), carry, (int) cell[1]));
            } else {
                out.add(new BalancePoint(d.toString(), carry, 0));
            }
        }
        return out;
    }

    /** 某账户某日流水，对账单与 CSV 共用。 */
    public List<BankTxn> listDayTxns(String accountNo, LocalDate date) {
        return txns.listOfDay(accountNo, date);
    }

    /**
     * 入账：同一账号 + 业务类型 + 关联号只认一次，重复调用返回已有结果。
     *
     * @param dto 入参
     * @return 入账后的账户
     */
    @Transactional
    public BankAccount deposit(DepositDTO dto) {
        BankAccount account = require(dto.accountNo());
        if (Enums.AccountStatus.CLOSED.name().equals(account.getStatus())) {
            throw new BizException("账户已销户，不能入账：" + account.getAccountNo());
        }
        if (Enums.AccountStatus.FROZEN.name().equals(account.getStatus())) {
            log.info("冻结户入账，只收不付：{} 金额 {}", account.getAccountNo(), dto.amountMinor());
        }
        String bizType = dto.bizType() == null || dto.bizType().isBlank()
                ? Enums.BizType.ACQUIRING_SETTLE.name() : dto.bizType();
        if (txns.existsByRef(account.getAccountNo(), bizType, dto.refNo())) {
            log.info("入账重复请求，按幂等返回：{} {} {}", account.getAccountNo(), bizType, dto.refNo());
            return require(account.getAccountNo());
        }
        accountMapper.addBalance(account.getAccountNo(), dto.amountMinor());
        BankAccount after = require(account.getAccountNo());

        BankTxn txn = new BankTxn();
        txn.setTxnNo(IdGen.next("BTX"));
        txn.setAccountNo(account.getAccountNo());
        txn.setDirection(Enums.Direction.CREDIT.name());
        txn.setAmountMinor(dto.amountMinor());
        txn.setBalanceAfterMinor(after.getBalanceMinor());
        txn.setCurrency(dto.currency() == null || dto.currency().isBlank() ? account.getCurrency() : dto.currency());
        txn.setBizType(bizType);
        txn.setCounterpartyName(dto.counterpartyName());
        txn.setRefNo(dto.refNo());
        txn.setRemark(dto.remark());
        txn.setOccurredAt(LocalDateTime.now());
        txn.setCreatedAt(LocalDateTime.now());
        txns.save(txn);
        return after;
    }

    /** 当日收入/支出合计，供总览使用。 */
    public long sumCredit(String accountNo, LocalDate date) {
        return txnMapper.sumCredit(accountNo, date.toString());
    }

    /** 当日支出合计。 */
    public long sumDebit(String accountNo, LocalDate date) {
        return txnMapper.sumDebit(accountNo, date.toString());
    }

    /** 当日动账笔数。 */
    public long countOfDay(String accountNo, LocalDate date) {
        return txnMapper.countOfDay(accountNo, date.toString());
    }

    /** 冲正业务类型，红字流水的 bizType 固定为它。 */
    public static final String BIZ_REVERSAL = Enums.BizType.REVERSAL.name();

    /**
     * 差错冲正：按原流水生成一笔反向红字流水，原流水不动，记账域补红字分录。
     *
     * <p>冲正只有一次机会：同一笔原流水不能重复冲，冲正流水本身也不能再被冲。
     * 入账类流水冲正即扣回余额，允许账户出现负余额（内部账在差错场景下可短暂垫付）。
     *
     * @param txnNo  原流水号
     * @param reason 冲正原因
     * @return 冲正流水
     */
    @Transactional
    public BankTxn reverse(String txnNo, String reason) {
        BankTxn ori = txns.findByTxnNo(txnNo);
        if (ori == null) {
            throw new BizException("流水不存在：" + txnNo);
        }
        if (BIZ_REVERSAL.equals(ori.getBizType())) {
            throw new BizException("冲正流水不能再冲正：" + txnNo);
        }
        if (txns.existsByRef(ori.getAccountNo(), BIZ_REVERSAL, txnNo)) {
            throw new BizException("该流水已冲正：" + txnNo);
        }
        boolean wasCredit = Enums.Direction.CREDIT.name().equals(ori.getDirection());
        long delta = wasCredit ? -ori.getAmountMinor() : ori.getAmountMinor();
        accountMapper.addBalance(ori.getAccountNo(), delta);
        BankAccount after = require(ori.getAccountNo());

        BankTxn rev = new BankTxn();
        rev.setTxnNo(IdGen.next("BTX"));
        rev.setAccountNo(ori.getAccountNo());
        rev.setDirection(wasCredit ? Enums.Direction.DEBIT.name() : Enums.Direction.CREDIT.name());
        rev.setAmountMinor(ori.getAmountMinor());
        rev.setBalanceAfterMinor(after.getBalanceMinor());
        rev.setCurrency(ori.getCurrency());
        rev.setBizType(BIZ_REVERSAL);
        rev.setCounterpartyName(ori.getCounterpartyName());
        rev.setRefNo(txnNo);
        rev.setRemark("冲正" + bizLabel(ori.getBizType()) + "：" + (reason == null || reason.isBlank() ? "差错调整" : reason));
        rev.setOccurredAt(LocalDateTime.now());
        rev.setCreatedAt(LocalDateTime.now());
        txns.save(rev);
        log.info("冲正完成 原流水={} 冲正流水={} 金额={}", txnNo, rev.getTxnNo(), ori.getAmountMinor());
        return rev;
    }

    /** 冲正摘要里带原业务类型的中文名，别把枚举 code 漏到界面和回单上。 */
    private String bizLabel(String code) {
        for (Enums.BizType b : Enums.BizType.values()) {
            if (b.name().equals(code)) {
                return " " + b.label();
            }
        }
        return code == null ? "" : " " + code;
    }
}