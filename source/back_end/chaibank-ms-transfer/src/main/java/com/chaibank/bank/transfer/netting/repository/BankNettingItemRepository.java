package com.chaibank.transfer.netting.repository;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.chaibank.transfer.netting.entity.BankNettingItem;
import com.chaibank.transfer.netting.mapper.BankNettingItemMapper;
import org.springframework.stereotype.Repository;

import java.util.List;

/** 轧差净额明细仓储。 */
@Repository
public class BankNettingItemRepository extends ServiceImpl<BankNettingItemMapper, BankNettingItem> {

    /** 一个批次的全部净额明细，净付在前。 */
    public List<BankNettingItem> listByBatch(String batchNo) {
        return list(Wrappers.<BankNettingItem>lambdaQuery()
                .eq(BankNettingItem::getBatchNo, batchNo)
                .orderByAsc(BankNettingItem::getNetMinor));
    }

    /** 批次结算后把明细一并置为已结算。 */
    public void markSettled(String batchNo) {
        update(Wrappers.<BankNettingItem>lambdaUpdate()
                .eq(BankNettingItem::getBatchNo, batchNo)
                .set(BankNettingItem::getStatus, "SETTLED"));
    }
}
