package com.chaibank.transfer.netting.repository;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.chaibank.transfer.netting.entity.BankNettingBatch;
import com.chaibank.transfer.netting.mapper.BankNettingBatchMapper;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

/** 轧差批次仓储。 */
@Repository
public class BankNettingBatchRepository extends ServiceImpl<BankNettingBatchMapper, BankNettingBatch> {

    /** 按批次号查。 */
    public Optional<BankNettingBatch> findByNo(String batchNo) {
        return Optional.ofNullable(getOne(Wrappers.<BankNettingBatch>lambdaQuery()
                .eq(BankNettingBatch::getBatchNo, batchNo)));
    }

    /** 最近批次。 */
    public List<BankNettingBatch> latest(int limit) {
        return list(Wrappers.<BankNettingBatch>lambdaQuery()
                .orderByDesc(BankNettingBatch::getCreatedAt)
                .last("limit " + limit));
    }
}
