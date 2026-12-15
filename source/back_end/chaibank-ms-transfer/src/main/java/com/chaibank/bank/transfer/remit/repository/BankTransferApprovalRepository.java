package com.chaibank.transfer.remit.repository;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.chaibank.transfer.remit.entity.BankTransferApproval;
import com.chaibank.transfer.remit.mapper.BankTransferApprovalMapper;
import org.springframework.stereotype.Repository;

import java.util.List;

/** 复核留痕仓储。 */
@Repository
public class BankTransferApprovalRepository extends ServiceImpl<BankTransferApprovalMapper, BankTransferApproval> {

    /** 某笔转账的全部动作，按时间正序。 */
    public List<BankTransferApproval> listByTransfer(String transferNo) {
        return list(Wrappers.<BankTransferApproval>lambdaQuery()
                .eq(BankTransferApproval::getTransferNo, transferNo)
                .orderByAsc(BankTransferApproval::getCreatedAt));
    }
}