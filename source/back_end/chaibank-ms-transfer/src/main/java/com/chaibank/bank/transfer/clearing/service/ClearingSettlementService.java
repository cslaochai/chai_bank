package com.chaibank.transfer.clearing.service;

import com.chaibank.account.entity.BankAccount;
import com.chaibank.account.entity.BankTxn;
import com.chaibank.account.mapper.BankAccountMapper;
import com.chaibank.account.repository.BankAccountRepository;
import com.chaibank.account.repository.BankTxnRepository;
import com.chaibank.common.BizException;
import com.chaibank.common.Enums;
import com.chaibank.common.IdGen;
import com.chaibank.transfer.clearing.entity.BankParticipant;
import com.chaibank.transfer.netting.entity.BankNettingBatch;
import com.chaibank.transfer.netting.entity.BankNettingItem;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

/**
 * 清算账务：把清算报文落到本行账上，让「报文 → 流水 → 分录 → 余额」四层对得上。
 *
 * <p>规则只有三条，和真实清算行的处理一致：
 * 付款成员在本行有清算账户就扣账，收款成员有账户就入账，日终轧差按净额再划一次。
 * 对端是境外同业（本行没有它的账户）时不记本行账，头寸挂在清算机构，只在报文层留痕。
 * 同一报文号 + 同一业务类型只记一次，重复调用按幂等跳过。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ClearingSettlementService {

    /** 汇款付款腿。 */
    public static final String BIZ_SEND = Enums.BizType.CLEARING_SEND.name();
    /** 汇款收款腿。 */
    public static final String BIZ_RECEIVE = Enums.BizType.CLEARING_RECEIVE.name();
    /** 轧差净额结算。 */
    public static final String BIZ_NET = Enums.BizType.CLEARING_NET.name();
    /** 退汇冲账。 */
    public static final String BIZ_RETURN = Enums.BizType.CLEARING_RETURN.name();

    private final BankAccountRepository accounts;
    private final BankAccountMapper accountMapper;
    private final BankTxnRepository txns;

    /**
     * 付款腿：付款成员在本行有清算账户时扣账，可用余额不够时动用日间透支额度。
     *
     * @param payer         付款成员
     * @param amountMinor   金额（分）
     * @param currency      币种
     * @param refNo         报文号
     * @param payeeName     收款人
     * @param payeeAccount  收款账号
     * @return 扣账结果：PAID 余额扣、OVERDRAFT 透支扣、INSUFFICIENT 额度不足需排队、NO_ACCOUNT 无需记本行账
     */
    @Transactional
    public DebitOutcome debitPayer(BankParticipant payer, long amountMinor, String currency, String refNo,
                                   String payeeName, String payeeAccount) {
        Optional<BankAccount> target = local(payer);
        if (target.isEmpty()) {
            log.info("清算付款腿跳过：{} 在本行无清算账户，头寸挂清算机构", payer.getParticipantNo());
            return DebitOutcome.NO_ACCOUNT;
        }
        BankAccount account = target.get();
        if (txns.existsByRef(account.getAccountNo(), BIZ_SEND, refNo)) {
            return DebitOutcome.PAID;
        }
        if (accountMapper.debitIfEnough(account.getAccountNo(), amountMinor) > 0) {
            after(account, amountMinor, Enums.Direction.DEBIT, currency, BIZ_SEND,
                    payeeName, payeeAccount, refNo, "跨境汇款付" + payer.getParticipantNo());
            return DebitOutcome.PAID;
        }
        long limit = payer.getOverdraftLimitMinor() == null ? 0L : payer.getOverdraftLimitMinor();
        long available = account.getAvailableMinor() == null ? 0L : account.getAvailableMinor();
        if (amountMinor <= available + limit) {
            accountMapper.addBalance(account.getAccountNo(), -amountMinor);
            after(account, amountMinor, Enums.Direction.DEBIT, currency, BIZ_SEND,
                    payeeName, payeeAccount, refNo, "跨境汇款付" + payer.getParticipantNo() + "（日间透支）");
            log.info("清算付款腿动用透支：{} 可用 {} 额度 {} 金额 {}", account.getAccountNo(), available, limit, amountMinor);
            return DebitOutcome.OVERDRAFT;
        }
        log.info("清算付款腿额度不足转排队：{} 可用 {} 额度 {} 金额 {}",
                account.getAccountNo(), available, limit, amountMinor);
        return DebitOutcome.INSUFFICIENT;
    }

    /**
     * 收款腿：收款成员在本行有清算账户时入账。
     *
     * @param payee        收款成员
     * @param amountMinor  金额（分）
     * @param currency     币种
     * @param refNo        报文号
     * @param payerName    付款人
     * @param payerAccount 付款账号
     */
    @Transactional
    public void creditPayee(BankParticipant payee, long amountMinor, String currency, String refNo,
                            String payerName, String payerAccount) {
        Optional<BankAccount> target = local(payee);
        if (target.isEmpty()) {
            log.info("清算收款腿跳过：{} 在本行无清算账户，头寸挂清算机构", payee.getParticipantNo());
            return;
        }
        BankAccount account = target.get();
        if (txns.existsByRef(account.getAccountNo(), BIZ_RECEIVE, refNo)) {
            return;
        }
        accountMapper.addBalance(account.getAccountNo(), amountMinor);
        after(account, amountMinor, Enums.Direction.CREDIT, currency, BIZ_RECEIVE,
                payerName, payerAccount, refNo, "跨境汇款收" + payee.getParticipantNo());
    }

    /**
     * 日终轧差结算：按成员净额划拨，净收入账、净付出账，零净额不动。
     *
     * @param batch 轧差批次
     * @param items 成员净额
     * @return 实际动账的成员数
     */
    @Transactional
    public int settleNetting(BankNettingBatch batch, List<BankNettingItem> items) {
        // 一阶段：先校验所有净付成员头寸充足，任何一家不够整批不结算（轧差不做透支）
        for (BankNettingItem item : items) {
            long net = item.getNetMinor() == null ? 0L : item.getNetMinor();
            if (net >= 0 || item.getSettleAccountNo() == null || item.getSettleAccountNo().isBlank()) {
                continue;
            }
            BankAccount acc = accounts.findByAccountNo(item.getSettleAccountNo()).orElse(null);
            if (acc == null) {
                continue;
            }
            if (txns.existsByRef(acc.getAccountNo(), BIZ_NET, batch.getBatchNo())) {
                continue;
            }
            long available = acc.getAvailableMinor() == null ? 0L : acc.getAvailableMinor();
            if (available < Math.abs(net)) {
                throw new BizException("成员 " + item.getParticipantNo() + " 清算账户头寸不足，批次不能结算：需 "
                        + Math.abs(net) + " 分，可用 " + available + " 分");
            }
        }
        int moved = 0;
        for (BankNettingItem item : items) {
            long net = item.getNetMinor() == null ? 0L : item.getNetMinor();
            if (net == 0 || item.getSettleAccountNo() == null || item.getSettleAccountNo().isBlank()) {
                continue;
            }
            Optional<BankAccount> target = accounts.findByAccountNo(item.getSettleAccountNo());
            if (target.isEmpty()) {
                continue;
            }
            BankAccount account = target.get();
            if (txns.existsByRef(account.getAccountNo(), BIZ_NET, batch.getBatchNo())) {
                continue;
            }
            long amount = Math.abs(net);
            Enums.Direction dir = net > 0 ? Enums.Direction.CREDIT : Enums.Direction.DEBIT;
            if (dir == Enums.Direction.DEBIT && accountMapper.debitIfEnough(account.getAccountNo(), amount) == 0) {
                log.warn("轧差净付出账余额不足，跳过：{} 需 {} 分", account.getAccountNo(), amount);
                continue;
            }
            if (dir == Enums.Direction.CREDIT) {
                accountMapper.addBalance(account.getAccountNo(), amount);
            }
            BankAccount after = accounts.findByAccountNo(account.getAccountNo()).orElseThrow();
            write(account.getAccountNo(), dir, amount, after.getBalanceMinor(), batch.getCurrency(), BIZ_NET,
                    "清算机构", null, batch.getBatchNo(),
                    "日终轧差" + (dir == Enums.Direction.CREDIT ? "净收" : "净付"));
            moved++;
        }
        log.info("轧差结算动账 {} 家成员，批次 {}", moved, batch.getBatchNo());
        return moved;
    }

    /**
     * 退汇冲账：原付款成员账户退回金额，收款成员有本行账户的同步扣回。
     *
     * @param payer      原付款成员
     * @param payee      原收款成员
     * @param amountMinor 金额（分）
     * @param currency   币种
     * @param refNo      原报文号
     */
    @Transactional
    public void reverseReturn(BankParticipant payer, BankParticipant payee, long amountMinor,
                              String currency, String refNo) {
        Optional<BankAccount> payerAccount = local(payer);
        if (payerAccount.isPresent()) {
            BankAccount account = payerAccount.get();
            if (!txns.existsByRef(account.getAccountNo(), BIZ_RETURN, refNo)) {
                accountMapper.addBalance(account.getAccountNo(), amountMinor);
                BankAccount after = accounts.findByAccountNo(account.getAccountNo()).orElseThrow();
                write(account.getAccountNo(), Enums.Direction.CREDIT, amountMinor, after.getBalanceMinor(),
                        currency, BIZ_RETURN, payee.getName(), payee.getSettleAccountNo(), refNo, "跨境退汇入账");
            }
        }
        Optional<BankAccount> payeeAccount = local(payee);
        if (payeeAccount.isPresent()) {
            BankAccount account = payeeAccount.get();
            if (!txns.existsByRef(account.getAccountNo(), BIZ_RETURN, refNo)) {
                if (accountMapper.debitIfEnough(account.getAccountNo(), amountMinor) == 0) {
                    log.warn("退汇扣回收款方余额不足：{} 需 {} 分", account.getAccountNo(), amountMinor);
                    return;
                }
                BankAccount after = accounts.findByAccountNo(account.getAccountNo()).orElseThrow();
                write(account.getAccountNo(), Enums.Direction.DEBIT, amountMinor, after.getBalanceMinor(),
                        currency, BIZ_RETURN, payer.getName(), payer.getSettleAccountNo(), refNo, "跨境退汇扣回");
            }
        }
    }

    /** 清算付款腿结果。 */
    public enum DebitOutcome {
        /** 余额足够，正常扣账。 */
        PAID,
        /** 动用日间透支额度扣账。 */
        OVERDRAFT,
        /** 余额与额度都不够，报文需排队。 */
        INSUFFICIENT,
        /** 成员在本行没有清算账户，不记本行账。 */
        NO_ACCOUNT
    }

    /** 成员在本行的清算账户，没有则视为外部同业。 */
    private Optional<BankAccount> local(BankParticipant p) {
        if (p.getSettleAccountNo() == null || p.getSettleAccountNo().isBlank()) {
            return Optional.empty();
        }
        return accounts.findByAccountNo(p.getSettleAccountNo());
    }

    /** 动账后补一行流水，余额取最新账面。 */
    private void after(BankAccount account, long amountMinor, Enums.Direction dir, String currency,
                       String bizType, String cpName, String cpAccount, String refNo, String remark) {
        BankAccount latest = accounts.findByAccountNo(account.getAccountNo()).orElseThrow();
        write(account.getAccountNo(), dir, amountMinor, latest.getBalanceMinor(),
                currency, bizType, cpName, cpAccount, refNo, remark);
    }

    private void write(String accountNo, Enums.Direction direction, long amountMinor, long balanceAfter,
                       String currency, String bizType, String cpName, String cpAccount,
                       String refNo, String remark) {
        BankTxn txn = new BankTxn();
        txn.setTxnNo(IdGen.next("BTX"));
        txn.setAccountNo(accountNo);
        txn.setDirection(direction.name());
        txn.setAmountMinor(amountMinor);
        txn.setBalanceAfterMinor(balanceAfter);
        txn.setCurrency(currency);
        txn.setBizType(bizType);
        txn.setCounterpartyName(cpName);
        txn.setCounterpartyAccount(cpAccount);
        txn.setRefNo(refNo);
        txn.setRemark(remark);
        txn.setOccurredAt(LocalDateTime.now());
        txn.setCreatedAt(LocalDateTime.now());
        txns.save(txn);
    }
}