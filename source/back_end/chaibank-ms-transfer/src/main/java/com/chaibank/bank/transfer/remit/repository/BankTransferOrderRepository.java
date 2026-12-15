package com.chaibank.transfer.remit.repository;

import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.chaibank.transfer.remit.entity.BankTransferOrder;
import com.chaibank.transfer.remit.mapper.BankTransferOrderMapper;
import org.springframework.stereotype.Repository;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

/** 转账指令仓储。 */
@Repository
public class BankTransferOrderRepository extends ServiceImpl<BankTransferOrderMapper, BankTransferOrder> {

    /** 按指令号取，幂等用。 */
    public Optional<BankTransferOrder> findByNo(String transferNo) {
        return Optional.ofNullable(getOne(Wrappers.<BankTransferOrder>lambdaQuery()
                .eq(BankTransferOrder::getTransferNo, transferNo)));
    }

    /** 分页，可按状态、类型、付款账号过滤。 */
    public IPage<BankTransferOrder> page(String status, String transferType, String payerAccountNo,
                                        int page, int size) {
        return page(new Page<>(page, size), Wrappers.<BankTransferOrder>lambdaQuery()
                .eq(status != null && !status.isBlank(), BankTransferOrder::getStatus, status)
                .eq(transferType != null && !transferType.isBlank(), BankTransferOrder::getTransferType, transferType)
                .eq(payerAccountNo != null && !payerAccountNo.isBlank(),
                        BankTransferOrder::getPayerAccountNo, payerAccountNo)
                .orderByDesc(BankTransferOrder::getSubmittedAt));
    }

    /** 待复核列表，先来先审。 */
    public List<BankTransferOrder> listPending(int limit) {
        return list(Wrappers.<BankTransferOrder>lambdaQuery()
                .eq(BankTransferOrder::getStatus, "PENDING_APPROVAL")
                .orderByAsc(BankTransferOrder::getSubmittedAt)
                .last("limit " + limit));
    }

    /** 某账户当日已受理（未被退回/撤销）的金额合计，算日累计限额用。 */
    public long sumAcceptedOfDay(String accountNo, LocalDateTime from) {
        return list(Wrappers.<BankTransferOrder>lambdaQuery()
                .eq(BankTransferOrder::getPayerAccountNo, accountNo)
                .ge(BankTransferOrder::getSubmittedAt, from)
                .notIn(BankTransferOrder::getStatus, "REJECTED", "CANCELLED"))
                .stream()
                .mapToLong(o -> o.getAmountMinor() == null ? 0L : o.getAmountMinor())
                .sum();
    }

    /** 某录入人当日已受理金额合计，算操作员日累计限额用。 */
    public long sumAcceptedByMakerOfDay(String maker, LocalDateTime from) {
        return list(Wrappers.<BankTransferOrder>lambdaQuery()
                .eq(BankTransferOrder::getMaker, maker)
                .ge(BankTransferOrder::getSubmittedAt, from)
                .notIn(BankTransferOrder::getStatus, "REJECTED", "CANCELLED"))
                .stream()
                .mapToLong(o -> o.getAmountMinor() == null ? 0L : o.getAmountMinor())
                .sum();
    }
}