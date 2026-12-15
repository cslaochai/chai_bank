package com.chaibank.transfer.batch.repository;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.chaibank.transfer.batch.entity.BankBatchPaymentItem;
import com.chaibank.transfer.batch.mapper.BankBatchPaymentItemMapper;
import org.springframework.stereotype.Repository;

import java.util.List;

/** 批量代发明细仓储。 */
@Repository
public class BankBatchPaymentItemRepository extends ServiceImpl<BankBatchPaymentItemMapper, BankBatchPaymentItem> {

    /** 按批次取全部明细，按批内序号排。 */
    public List<BankBatchPaymentItem> listByBatch(String batchNo) {
        return list(Wrappers.<BankBatchPaymentItem>lambdaQuery()
                .eq(BankBatchPaymentItem::getBatchNo, batchNo)
                .orderByAsc(BankBatchPaymentItem::getSeqNo));
    }

    /** 只取失败明细，回执里给客户看。 */
    public List<BankBatchPaymentItem> listFailed(String batchNo) {
        return list(Wrappers.<BankBatchPaymentItem>lambdaQuery()
                .eq(BankBatchPaymentItem::getBatchNo, batchNo)
                .eq(BankBatchPaymentItem::getStatus, "FAILED")
                .orderByAsc(BankBatchPaymentItem::getSeqNo));
    }
}