package com.chaibank.transfer.service;

import com.baomidou.mybatisplus.core.metadata.IPage;
import com.chaibank.account.entity.BankAccount;
import com.chaibank.account.entity.BankTxn;
import com.chaibank.account.mapper.BankAccountMapper;
import com.chaibank.account.repository.BankAccountRepository;
import com.chaibank.account.repository.BankTxnRepository;
import com.chaibank.common.BizException;
import com.chaibank.common.Enums;
import com.chaibank.common.IdGen;
import com.chaibank.transfer.dto.PayoutDTO;
import com.chaibank.transfer.entity.PayoutOrder;
import com.chaibank.transfer.repository.PayoutOrderRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.List;

/**
 * 出款域：受理即扣账，成功终态不回写金额，退汇则反向入账。
 *
 * <p>受理扣账、失败冲正，是银行出款最常见的一套账务处理；
 * 比「先圈存、成功再扣」更容易在流水上看出钱到底走没走。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class PayoutService {

    /** 受理后多久转处理中。 */
    private static final Duration TO_PROCESSING = Duration.ofSeconds(2);
    /** 受理后多久出终态。 */
    private static final Duration TO_FINAL = Duration.ofSeconds(6);

    private final PayoutOrderRepository orders;
    private final BankAccountRepository accounts;
    private final BankAccountMapper accountMapper;
    private final BankTxnRepository txns;
    private final com.chaibank.account.service.AccountFreezeService freezeService;
    private final com.chaibank.account.service.AccountLimitService limits;

    /**
     * 受理出款：校验账户与余额，扣账并生成 DEBIT 流水，落 ACCEPTED。
     *
     * @param dto 入参
     * @return 出款单
     */
    @Transactional
    public PayoutOrder submit(PayoutDTO dto) {
        var existing = orders.findByNo(dto.payoutNo());
        if (existing.isPresent()) {
            log.info("出款指令重复提交，按幂等返回：{}", dto.payoutNo());
            return existing.get();
        }
        BankAccount payer = accounts.findByAccountNo(dto.payerAccountNo())
                .orElseThrow(() -> new BizException("付款账户不存在：" + dto.payerAccountNo()));
        if (!"ACTIVE".equals(payer.getStatus())) {
            throw new BizException("付款账户状态不可出款：" + payer.getStatus());
        }
        freezeService.assertPayable(payer.getAccountNo());
        // 限额在扣账前校验：超限直接拒，不写流水、不落单
        limits.checkDebit(payer.getAccountNo(), dto.amountMinor());
        if (accountMapper.debitIfEnough(payer.getAccountNo(), dto.amountMinor()) == 0) {
            throw new BizException("可用余额不足，当前可用 "
                    + payer.getAvailableMinor() / 100.0 + " " + payer.getCurrency());
        }
        BankAccount after = accounts.findByAccountNo(payer.getAccountNo()).orElseThrow();

        BankTxn txn = new BankTxn();
        txn.setTxnNo(IdGen.next("BTX"));
        txn.setAccountNo(payer.getAccountNo());
        txn.setDirection(Enums.Direction.DEBIT.name());
        txn.setAmountMinor(dto.amountMinor());
        txn.setBalanceAfterMinor(after.getBalanceMinor());
        txn.setCurrency(dto.currency() == null || dto.currency().isBlank() ? payer.getCurrency() : dto.currency());
        txn.setBizType(Enums.BizType.PAYOUT.name());
        txn.setCounterpartyName(dto.payeeName());
        txn.setCounterpartyAccount(dto.payeeAccountNo());
        txn.setRefNo(dto.payoutNo());
        txn.setRemark(dto.remark() == null ? "出款" : dto.remark());
        txn.setOccurredAt(LocalDateTime.now());
        txn.setCreatedAt(LocalDateTime.now());
        txns.save(txn);

        PayoutOrder order = new PayoutOrder();
        order.setPayoutNo(dto.payoutNo());
        order.setPayerAccountNo(dto.payerAccountNo());
        order.setOrgNo(payer.getOrgNo());
        order.setPayeeName(dto.payeeName());
        order.setPayeeAccountNo(dto.payeeAccountNo());
        order.setPayeeBank(dto.payeeBank());
        order.setAmountMinor(dto.amountMinor());
        order.setCurrency(txn.getCurrency());
        order.setStatus(Enums.PayoutStatus.ACCEPTED.name());
        order.setSubmittedAt(LocalDateTime.now());
        orders.save(order);
        return order;
    }

    /** 分页查询出款单。 */
    public IPage<PayoutOrder> page(String status, String accountNo, int page, int size) {
        return orders.page(status, accountNo, page, size);
    }

    /** 按指令号取。 */
    public PayoutOrder require(String payoutNo) {
        return orders.findByNo(payoutNo).orElseThrow(() -> new BizException("出款单不存在：" + payoutNo));
    }

    /** 待处理笔数。 */
    public long pendingCount() {
        return orders.listPending().size();
    }

    /**
     * 推进一批待处理单：ACCEPTED → PROCESSING → SUCCESS / RETURNED。
     * 退汇时把金额反向入账并留一条 PAYOUT_RETURN 流水。
     */
    @Transactional
    public void advance() {
        List<PayoutOrder> pending = orders.listPending();
        for (PayoutOrder order : pending) {
            LocalDateTime now = LocalDateTime.now();
            Duration age = Duration.between(order.getSubmittedAt(), now);
            if (Enums.PayoutStatus.ACCEPTED.name().equals(order.getStatus())) {
                if (age.compareTo(TO_PROCESSING) >= 0) {
                    order.setStatus(Enums.PayoutStatus.PROCESSING.name());
                    orders.updateById(order);
                }
                continue;
            }
            if (age.compareTo(TO_FINAL) < 0) {
                continue;
            }
            if (shouldReturn(order)) {
                returnOrder(order, now);
            } else {
                order.setStatus(Enums.PayoutStatus.SUCCESS.name());
                order.setReceiptNo(IdGen.next("RCP"));
                order.setCompletedAt(now);
                orders.updateById(order);
            }
        }
    }

    /** 退汇判定：收款账号尾号 99 视为账户不存在；金额能被 97 整除视为收款行退回。 */
    private boolean shouldReturn(PayoutOrder order) {
        return order.getPayeeAccountNo().endsWith("99") || order.getAmountMinor() % 97 == 0;
    }

    /** 退汇：金额原路退回付款账户，并记一条入账流水。 */
    private void returnOrder(PayoutOrder order, LocalDateTime now) {
        accountMapper.addBalance(order.getPayerAccountNo(), order.getAmountMinor());
        BankAccount after = accounts.findByAccountNo(order.getPayerAccountNo()).orElseThrow();

        BankTxn txn = new BankTxn();
        txn.setTxnNo(IdGen.next("BTX"));
        txn.setAccountNo(order.getPayerAccountNo());
        txn.setDirection(Enums.Direction.CREDIT.name());
        txn.setAmountMinor(order.getAmountMinor());
        txn.setBalanceAfterMinor(after.getBalanceMinor());
        txn.setCurrency(order.getCurrency());
        txn.setBizType(Enums.BizType.PAYOUT_RETURN.name());
        txn.setCounterpartyName(order.getPayeeName());
        txn.setCounterpartyAccount(order.getPayeeAccountNo());
        txn.setRefNo(order.getPayoutNo());
        txn.setRemark("出款退汇：" + (order.getPayeeAccountNo().endsWith("99") ? "收款账户不存在" : "收款行退回"));
        txn.setOccurredAt(now);
        txn.setCreatedAt(now);
        txns.save(txn);

        order.setStatus(Enums.PayoutStatus.RETURNED.name());
        order.setFailCode(order.getPayeeAccountNo().endsWith("99") ? "R01" : "R02");
        order.setFailReason(order.getPayeeAccountNo().endsWith("99") ? "收款账户不存在" : "收款行退回");
        order.setCompletedAt(now);
        orders.updateById(order);
        log.info("出款退汇 {} 金额 {}", order.getPayoutNo(), order.getAmountMinor());
    }
}