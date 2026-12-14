package com.csb.bank.transfer.netting.vo;

import com.csb.bank.transfer.netting.entity.BankNettingBatch;
import com.csb.bank.transfer.netting.entity.BankNettingItem;

import java.util.List;

/**
 * 轧差结果：批次头 + 各成员净额 + 是否平衡。
 *
 * @param batch      批次头
 * @param items      成员净额明细
 * @param netSum     全体净额之和，必须为 0
 * @param balanced   是否通过多边平衡校验
 * @param savedTxn   本次实际纳入的报文笔数
 */
public record NettingRunVO(
        BankNettingBatch batch,
        List<BankNettingItem> items,
        long netSum,
        boolean balanced,
        int savedTxn) {
}
