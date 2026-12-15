package com.chaibank.transfer.batch.service;

import com.chaibank.common.Enums;
import com.chaibank.transfer.remit.dto.TransferDTO;
import com.chaibank.transfer.remit.entity.BankTransferOrder;
import com.chaibank.transfer.remit.service.TransferService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * 批内单笔执行器：每笔独立事务。
 *
 * <p>批里有一笔校验不过（账号不存在、余额不足），不能把整批已成功的行一起回滚，
 * 所以每笔走 REQUIRES_NEW，失败只废掉自己那一行。
 */
@Component
@RequiredArgsConstructor
public class BatchItemExecutor {

    private final TransferService transfers;

    /**
     * 执行一笔：录指令，达阈值就用批次复核人放行。
     *
     * @param dto     转账入参
     * @param checker 批次复核人
     * @return 转账指令
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public BankTransferOrder run(TransferDTO dto, String checker) {
        BankTransferOrder order = transfers.submit(dto);
        if (Enums.TransferStatus.PENDING_APPROVAL.name().equals(order.getStatus())) {
            order = transfers.approve(order.getTransferNo(), checker, "批量代发批次复核");
        }
        return order;
    }
}