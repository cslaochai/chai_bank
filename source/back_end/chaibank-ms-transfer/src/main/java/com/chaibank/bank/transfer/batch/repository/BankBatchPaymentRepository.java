package com.chaibank.transfer.batch.repository;

import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.chaibank.transfer.batch.entity.BankBatchPayment;
import com.chaibank.transfer.batch.mapper.BankBatchPaymentMapper;
import org.springframework.stereotype.Repository;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

/** 批量代发批次仓储。 */
@Repository
public class BankBatchPaymentRepository extends ServiceImpl<BankBatchPaymentMapper, BankBatchPayment> {

    /** 按批次号取。 */
    public Optional<BankBatchPayment> findByNo(String batchNo) {
        return Optional.ofNullable(getOne(Wrappers.<BankBatchPayment>lambdaQuery()
                .eq(BankBatchPayment::getBatchNo, batchNo)));
    }

    /** 分页：状态与类型可空。 */
    public IPage<BankBatchPayment> page(String status, String batchType, int page, int size) {
        return page(new Page<>(page, size), Wrappers.<BankBatchPayment>lambdaQuery()
                .eq(status != null && !status.isBlank(), BankBatchPayment::getStatus, status)
                .eq(batchType != null && !batchType.isBlank(), BankBatchPayment::getBatchType, batchType)
                .orderByDesc(BankBatchPayment::getCreatedAt));
    }

    /** 待复核批次，先录先办。 */
    public List<BankBatchPayment> listPending(int limit) {
        return list(Wrappers.<BankBatchPayment>lambdaQuery()
                .eq(BankBatchPayment::getStatus, "PENDING_APPROVAL")
                .orderByAsc(BankBatchPayment::getCreatedAt)
                .last("limit " + limit));
    }

    /** 某付款账户当日已提交批次的合计金额，用于日累计口径。 */
    public long sumAcceptedOfDay(String payerAccountNo, LocalDateTime from) {
        return list(Wrappers.<BankBatchPayment>lambdaQuery()
                .eq(BankBatchPayment::getPayerAccountNo, payerAccountNo)
                .ge(BankBatchPayment::getCreatedAt, from)
                .in(BankBatchPayment::getStatus, "VALIDATED", "PENDING_APPROVAL", "PROCESSING", "DONE", "PARTIAL_FAILED"))
                .stream().mapToLong(b -> b.getTotalAmountMinor() == null ? 0L : b.getTotalAmountMinor()).sum();
    }

    /** 某录入人当日已提交批次合计，算操作员日累计限额用。 */
    public long sumAcceptedByMakerOfDay(String maker, LocalDateTime from) {
        return list(Wrappers.<BankBatchPayment>lambdaQuery()
                .eq(BankBatchPayment::getMaker, maker)
                .ge(BankBatchPayment::getCreatedAt, from)
                .in(BankBatchPayment::getStatus, "VALIDATED", "PENDING_APPROVAL", "PROCESSING", "DONE", "PARTIAL_FAILED"))
                .stream().mapToLong(b -> b.getTotalAmountMinor() == null ? 0L : b.getTotalAmountMinor()).sum();
    }
}