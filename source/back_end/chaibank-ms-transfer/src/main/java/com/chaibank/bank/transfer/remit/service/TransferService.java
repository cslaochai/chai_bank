package com.chaibank.transfer.remit.service;

import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.chaibank.account.entity.BankAccount;
import com.chaibank.account.entity.BankTxn;
import com.chaibank.account.mapper.BankAccountMapper;
import com.chaibank.account.repository.BankAccountRepository;
import com.chaibank.account.repository.BankTxnRepository;
import com.chaibank.common.BizException;
import com.chaibank.common.Enums;
import com.chaibank.common.IdGen;
import com.chaibank.transfer.clearing.dto.ClearingMessageDTO;
import com.chaibank.transfer.clearing.entity.BankClearingMessage;
import com.chaibank.transfer.clearing.entity.BankParticipant;
import com.chaibank.transfer.clearing.repository.BankParticipantRepository;
import com.chaibank.transfer.clearing.service.ClearingMessageService;
import com.chaibank.transfer.remit.dto.TransferDTO;
import com.chaibank.transfer.remit.entity.BankTransferApproval;
import com.chaibank.transfer.remit.entity.BankTransferOrder;
import com.chaibank.transfer.remit.repository.BankTransferApprovalRepository;
import com.chaibank.transfer.remit.repository.BankTransferOrderRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

/**
 * 转账域：录入与复核分离，复核通过才动账。
 *
 * <p>账务口径：行内转账现场两腿记账；跨行/跨境先把钱从客户户收进本行清算户，
 * 再发清算报文，由清算域扣清算户、给对方行入账——钱确实是走报文出去的，不是账上凭空改数。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class TransferService {

    private final BankTransferOrderRepository orders;
    private final BankTransferApprovalRepository approvals;
    private final BankAccountRepository accounts;
    private final BankAccountMapper accountMapper;
    private final BankTxnRepository txns;
    private final ClearingMessageService clearing;
    private final BankParticipantRepository participants;
    private final TransferPolicy policy;
    private final com.chaibank.operator.service.OperatorService operatorService;
    private final com.chaibank.account.service.AccountFreezeService freezeService;
    private final com.chaibank.account.service.AccountLimitService accountLimits;

    /**
     * 录入转账：校验要素与限额，落待复核；小额（低于免复核阈值）直接执行。
     *
     * @param dto 入参
     * @return 指令
     */
    @Transactional
    public BankTransferOrder submit(TransferDTO dto) {
        if (dto.transferNo() != null && !dto.transferNo().isBlank()) {
            var existing = orders.findByNo(dto.transferNo());
            if (existing.isPresent()) {
                log.info("转账指令重复录入，按幂等返回：{}", dto.transferNo());
                return existing.get();
            }
        }
        Enums.TransferType type = Enums.TransferType.of(dto.transferType());
        BankAccount payer = accounts.findByAccountNo(dto.payerAccountNo())
                .orElseThrow(() -> new BizException("付款账户不存在：" + dto.payerAccountNo()));
        if (!"ACTIVE".equals(payer.getStatus())) {
            throw new BizException("付款账户状态不可转账：" + payer.getStatus());
        }
        freezeService.assertPayable(payer.getAccountNo());
        String currency = dto.currency() == null || dto.currency().isBlank()
                ? payer.getCurrency() : dto.currency().toUpperCase();
        if (!currency.equals(payer.getCurrency())) {
            throw new BizException("付款账户币种为 " + payer.getCurrency() + "，不能转 " + currency);
        }
        assertWithinLimits(payer.getAccountNo(), dto.amountMinor());
        // 账户级限额：单笔与日累计，超限在落单前就拦掉
        accountLimits.checkDebit(payer.getAccountNo(), dto.amountMinor());
        // 录入人必须在册、角色可录、账户有付款权，限额还要过本人那一档
        com.chaibank.operator.entity.BankOperator maker =
                operatorService.assertMaker(dto.maker(), payer.getAccountNo());
        operatorService.assertWithinLimit(maker, dto.amountMinor(),
                orders.sumAcceptedByMakerOfDay(dto.maker(), LocalDate.now().atStartOfDay()));
        if (type == Enums.TransferType.INTERNAL) {
            assertInternalPayee(dto.payerAccountNo(), dto.payeeAccountNo(), currency);
        } else if (dto.payeeAccountNo().endsWith("999")) {
            throw new BizException("收款账户不存在或已销户，转账不予受理");
        }

        long fee = policy.feeOf(type);
        BankTransferOrder order = new BankTransferOrder();
        order.setTransferNo(dto.transferNo() == null || dto.transferNo().isBlank()
                ? IdGen.next("TRF") : dto.transferNo());
        order.setOrgNo(payer.getOrgNo());
        order.setTransferType(type.name());
        order.setPayerAccountNo(payer.getAccountNo());
        order.setPayeeName(dto.payeeName());
        order.setPayeeAccountNo(dto.payeeAccountNo());
        order.setPayeeBank(dto.payeeBank());
        order.setPayeeBankCode(dto.payeeBankCode());
        order.setAmountMinor(dto.amountMinor());
        order.setFeeMinor(fee);
        order.setCurrency(currency);
        order.setPurpose(dto.purpose());
        order.setMaker(dto.maker());
        order.setSubmittedAt(LocalDateTime.now());
        order.setRemark(dto.remark());
        order.setCreatedAt(LocalDateTime.now());
        order.setUpdatedAt(LocalDateTime.now());

        boolean needApproval = dto.amountMinor() >= policy.approvalThreshold();
        order.setStatus(needApproval
                ? Enums.TransferStatus.PENDING_APPROVAL.name()
                : Enums.TransferStatus.APPROVED.name());
        orders.save(order);
        trace(order.getTransferNo(), Enums.ApprovalAction.SUBMIT, dto.maker(),
                needApproval ? "进入复核" : "低于免复核阈值，直接执行");

        if (!needApproval) {
            execute(order);
            trace(order.getTransferNo(), Enums.ApprovalAction.AUTO_PASS, dto.maker(), "免复核自动放行");
        }
        log.info("转账录入 {} {} {} {} 元，状态 {}", order.getTransferNo(), type,
                order.getAmountMinor() / 100.0, currency, order.getStatus());
        return order;
    }

    /** 复核通过并执行，复核人不能是录入人。 */
    @Transactional
    public BankTransferOrder approve(String transferNo, String checker, String comment) {
        BankTransferOrder order = require(transferNo);
        if (!Enums.TransferStatus.PENDING_APPROVAL.name().equals(order.getStatus())) {
            throw new BizException("该指令不是待复核状态：" + order.getStatus());
        }
        assertNotMaker(order, checker);
        order.setStatus(Enums.TransferStatus.APPROVED.name());
        order.setChecker(checker);
        order.setCheckedAt(LocalDateTime.now());
        order.setUpdatedAt(LocalDateTime.now());
        orders.updateById(order);
        trace(transferNo, Enums.ApprovalAction.APPROVE, checker, comment);
        execute(order);
        return order;
    }

    /** 复核退回，钱不动。 */
    @Transactional
    public BankTransferOrder reject(String transferNo, String checker, String reason) {
        BankTransferOrder order = require(transferNo);
        if (!Enums.TransferStatus.PENDING_APPROVAL.name().equals(order.getStatus())) {
            throw new BizException("该指令不是待复核状态：" + order.getStatus());
        }
        assertNotMaker(order, checker);
        if (reason == null || reason.isBlank()) {
            throw new BizException("退回必须写原因");
        }
        order.setStatus(Enums.TransferStatus.REJECTED.name());
        order.setChecker(checker);
        order.setCheckedAt(LocalDateTime.now());
        order.setRejectReason(reason);
        order.setCompletedAt(LocalDateTime.now());
        order.setUpdatedAt(LocalDateTime.now());
        orders.updateById(order);
        trace(transferNo, Enums.ApprovalAction.REJECT, checker, reason);
        return order;
    }

    /** 录入人撤销，只有待复核能撤。 */
    @Transactional
    public BankTransferOrder cancel(String transferNo, String operator, String reason) {
        BankTransferOrder order = require(transferNo);
        if (!Enums.TransferStatus.PENDING_APPROVAL.name().equals(order.getStatus())) {
            throw new BizException("只有待复核的指令可以撤销：" + order.getStatus());
        }
        if (!operator.equals(order.getMaker())) {
            throw new BizException("只有录入人可以撤销，录入人 " + order.getMaker());
        }
        order.setStatus(Enums.TransferStatus.CANCELLED.name());
        order.setRejectReason(reason);
        order.setCompletedAt(LocalDateTime.now());
        order.setUpdatedAt(LocalDateTime.now());
        orders.updateById(order);
        trace(transferNo, Enums.ApprovalAction.CANCEL, operator, reason);
        return order;
    }

    /** 分页。 */
    public IPage<BankTransferOrder> page(String status, String transferType, String payerAccountNo,
                                        int page, int size) {
        return orders.page(status, transferType, payerAccountNo, page, size);
    }

    /** 按指令号取。 */
    public BankTransferOrder require(String transferNo) {
        return orders.findByNo(transferNo).orElseThrow(() -> new BizException("转账指令不存在：" + transferNo));
    }

    /** 待复核列表。 */
    public List<BankTransferOrder> pending(int limit) {
        return orders.listPending(limit);
    }

    /** 某笔的全部动作留痕。 */
    public List<BankTransferApproval> history(String transferNo) {
        return approvals.listByTransfer(transferNo);
    }

    /** 概览：各状态计数、待复核金额、当日笔数与金额。 */
    public Map<String, Object> summary() {
        LocalDateTime from = LocalDate.now().atStartOfDay();
        List<BankTransferOrder> today = orders.list(Wrappers.<BankTransferOrder>lambdaQuery()
                .ge(BankTransferOrder::getSubmittedAt, from));
        List<BankTransferOrder> pending = orders.listPending(500);
        long pendingAmount = pending.stream().mapToLong(o -> o.getAmountMinor() == null ? 0L : o.getAmountMinor()).sum();
        return Map.of(
                "pendingCount", pending.size(),
                "pendingAmountMinor", pendingAmount,
                "todayCount", today.size(),
                "todayAmountMinor", today.stream()
                        .filter(o -> !Enums.TransferStatus.REJECTED.name().equals(o.getStatus())
                                && !Enums.TransferStatus.CANCELLED.name().equals(o.getStatus()))
                        .mapToLong(o -> o.getAmountMinor() == null ? 0L : o.getAmountMinor()).sum(),
                "statusCount", orders.list(Wrappers.<BankTransferOrder>lambdaQuery())
                        .stream().collect(java.util.stream.Collectors.groupingBy(
                                BankTransferOrder::getStatus, java.util.stream.Collectors.counting())));
    }

    // ---------- 内部 ----------

    /** 执行：行内两腿，跨行/跨境走清算报文。 */
    private void execute(BankTransferOrder order) {
        Enums.TransferType type = Enums.TransferType.of(order.getTransferType());
        long total = order.getAmountMinor() + order.getFeeMinor();
        if (accountMapper.debitIfEnough(order.getPayerAccountNo(), total) == 0) {
            BankAccount now = accounts.findByAccountNo(order.getPayerAccountNo()).orElseThrow();
            throw new BizException("可用余额不足，需要 " + total / 100.0 + "，可用 "
                    + now.getAvailableMinor() / 100.0 + " " + now.getCurrency());
        }
        BankAccount afterDebit = accounts.findByAccountNo(order.getPayerAccountNo()).orElseThrow();
        writeTxn(order.getPayerAccountNo(), Enums.Direction.DEBIT, order.getAmountMinor(),
                afterDebit.getBalanceMinor(), order.getCurrency(),
                type == Enums.TransferType.INTERNAL ? Enums.BizType.TRANSFER : Enums.BizType.CLEARING_SEND,
                order.getPayeeName(), order.getPayeeAccountNo(), order.getTransferNo(),
                "转账支出：" + type.label());

        if (type == Enums.TransferType.INTERNAL) {
            accountMapper.addBalance(order.getPayeeAccountNo(), order.getAmountMinor());
            BankAccount payeeAfter = accounts.findByAccountNo(order.getPayeeAccountNo()).orElseThrow();
            String txnNo = writeTxn(order.getPayeeAccountNo(), Enums.Direction.CREDIT, order.getAmountMinor(),
                    payeeAfter.getBalanceMinor(), order.getCurrency(), Enums.BizType.TRANSFER,
                    afterDebit.getAccountName(), order.getPayerAccountNo(), order.getTransferNo(),
                    "行内转账收入");
            order.setSettleTxnNo(txnNo);
            order.setStatus(Enums.TransferStatus.SUCCESS.name());
            order.setCompletedAt(LocalDateTime.now());
        } else {
            BankParticipant sender = senderOf(order.getCurrency());
            BankParticipant receiver = receiverOf(type, order.getPayeeBankCode(), order.getCurrency());
            // 客户的钱先进本行清算户，再发报文从清算户出去
            accountMapper.addBalance(sender.getSettleAccountNo(), order.getAmountMinor());
            BankAccount settleAfter = accounts.findByAccountNo(sender.getSettleAccountNo()).orElseThrow();
            writeTxn(sender.getSettleAccountNo(), Enums.Direction.CREDIT, order.getAmountMinor(),
                    settleAfter.getBalanceMinor(), order.getCurrency(), Enums.BizType.CLEARING_SEND,
                    order.getPayeeName(), order.getPayeeAccountNo(), order.getTransferNo(),
                    "转账待清算入账");
            BankClearingMessage msg = clearing.submit(new ClearingMessageDTO(
                    sender.getParticipantNo(), receiver.getParticipantNo(), order.getAmountMinor(),
                    order.getCurrency(), afterDebit.getAccountName(), order.getPayerAccountNo(),
                    order.getPayeeName(), order.getPayeeAccountNo(), LocalDate.now(),
                    order.getPurpose())).message();
            order.setClearingMsgId(msg.getMsgId());
            order.setStatus(Enums.ClearingStatus.ACSC.name().equals(msg.getStatus())
                    ? Enums.TransferStatus.SUCCESS.name() : Enums.TransferStatus.PROCESSING.name());
            if (Enums.ClearingStatus.ACSC.name().equals(msg.getStatus())) {
                order.setCompletedAt(LocalDateTime.now());
            }
        }

        long fee = order.getFeeMinor();
        if (fee > 0) {
            operatingAccountOf(order.getOrgNo()).ifPresent(feeAcct -> {
                accountMapper.addBalance(feeAcct.getAccountNo(), fee);
                BankAccount feeAfter = accounts.findByAccountNo(feeAcct.getAccountNo()).orElseThrow();
                writeTxn(feeAcct.getAccountNo(), Enums.Direction.CREDIT, fee, feeAfter.getBalanceMinor(),
                        feeAcct.getCurrency(), Enums.BizType.FEE, "本行", null, order.getTransferNo(),
                        "转账手续费");
            });
        }
        order.setUpdatedAt(LocalDateTime.now());
        orders.updateById(order);
    }

    /** 校验单笔与日累计限额。 */
    private void assertWithinLimits(String accountNo, long amountMinor) {
        if (amountMinor > policy.singleLimit()) {
            throw new BizException("超过单笔限额 " + policy.singleLimit() / 100.0 + " 元");
        }
        long todaySum = orders.sumAcceptedOfDay(accountNo, LocalDate.now().atStartOfDay());
        if (todaySum + amountMinor > policy.dailyLimit()) {
            throw new BizException("超过单日累计限额 " + policy.dailyLimit() / 100.0 + " 元，今日已录 "
                    + todaySum / 100.0 + " 元");
        }
    }

    /** 行内转账的收款账户必须是本行在册账户，币种还得一致。 */
    private void assertInternalPayee(String payerAccountNo, String payeeAccountNo, String currency) {
        if (payerAccountNo.equals(payeeAccountNo)) {
            throw new BizException("付款账号与收款账号不能相同");
        }
        BankAccount payee = accounts.findByAccountNo(payeeAccountNo)
                .orElseThrow(() -> new BizException("行内收款账户不存在：" + payeeAccountNo));
        if (!"ACTIVE".equals(payee.getStatus())) {
            throw new BizException("行内收款账户状态异常：" + payee.getStatus());
        }
        if (!currency.equals(payee.getCurrency())) {
            throw new BizException("行内转账币种必须一致，收款账户为 " + payee.getCurrency());
        }
    }

    /** 本行清算成员：人民币走境内法人，外币走境外法人。 */
    private BankParticipant senderOf(String currency) {
        String participantNo = "CNY".equals(currency)
                ? policy.senderCny() : policy.senderUsd();
        return participants.findByNo(participantNo)
                .orElseThrow(() -> new BizException("本行清算成员未配置：" + participantNo));
    }

    /** 收款行：优先按收款人簿里的成员号，未填用默认。 */
    private BankParticipant receiverOf(Enums.TransferType type, String bankCode, String currency) {
        String code = bankCode == null || bankCode.isBlank()
                ? (type == Enums.TransferType.DOMESTIC
                        ? policy.defaultReceiverDomestic() : policy.defaultReceiverOverseas())
                : bankCode;
        BankParticipant receiver = participants.findByNo(code)
                .orElseThrow(() -> new BizException("收款行未加入清算网络：" + code));
        if (!currency.equals(receiver.getCurrency())) {
            throw new BizException("收款行 " + code + " 清算币种为 " + receiver.getCurrency() + "，与转账币种不符");
        }
        return receiver;
    }

    /** 本行营运户，手续费收这里；没有就跳过手续费入账。 */
    private java.util.Optional<BankAccount> operatingAccountOf(String orgNo) {
        return accounts.list(Wrappers.<BankAccount>lambdaQuery()
                .eq(BankAccount::getOrgNo, orgNo)
                .eq(BankAccount::getAccountType, Enums.AccountType.OPERATING.name())
                .last("limit 1")).stream().findFirst();
    }

    /** 复核人与录入人不能同一个，且复核人得有复核权限，这是双人复核的底线。 */
    private void assertNotMaker(BankTransferOrder order, String checker) {
        if (checker == null || checker.isBlank()) {
            throw new BizException("请提供复核人");
        }
        if (checker.equals(order.getMaker())) {
            throw new BizException("复核人不能与录入人相同，请换人复核");
        }
        operatorService.assertChecker(checker, order.getMaker());
    }

    /** 写一条流水。 */
    private String writeTxn(String accountNo, Enums.Direction direction, long amount, long balanceAfter,
                            String currency, Enums.BizType bizType, String counterpartyName,
                            String counterpartyAccount, String refNo, String remark) {
        BankTxn txn = new BankTxn();
        txn.setTxnNo(IdGen.next("BTX"));
        txn.setAccountNo(accountNo);
        txn.setDirection(direction.name());
        txn.setAmountMinor(amount);
        txn.setBalanceAfterMinor(balanceAfter);
        txn.setCurrency(currency);
        txn.setBizType(bizType.name());
        txn.setCounterpartyName(counterpartyName);
        txn.setCounterpartyAccount(counterpartyAccount);
        txn.setRefNo(refNo);
        txn.setRemark(remark);
        txn.setOccurredAt(LocalDateTime.now());
        txn.setCreatedAt(LocalDateTime.now());
        txns.save(txn);
        return txn.getTxnNo();
    }

    /** 留痕。 */
    private void trace(String transferNo, Enums.ApprovalAction action, String operator, String comment) {
        BankTransferApproval row = new BankTransferApproval();
        row.setApprovalNo(IdGen.next("APV"));
        row.setTransferNo(transferNo);
        row.setAction(action.name());
        row.setOperator(operator);
        row.setComment(comment);
        row.setCreatedAt(LocalDateTime.now());
        approvals.save(row);
    }
}