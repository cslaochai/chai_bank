package com.chaibank.transfer.repository;

import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.chaibank.transfer.entity.PayoutOrder;
import com.chaibank.transfer.mapper.PayoutOrderMapper;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

/** 出款单仓储。 */
@Repository
public class PayoutOrderRepository extends ServiceImpl<PayoutOrderMapper, PayoutOrder> {

    /** 按指令号查，幂等用。 */
    public Optional<PayoutOrder> findByNo(String payoutNo) {
        return Optional.ofNullable(getOne(Wrappers.<PayoutOrder>lambdaQuery()
                .eq(PayoutOrder::getPayoutNo, payoutNo)));
    }

    /** 分页。 */
    public IPage<PayoutOrder> page(String status, String accountNo, int page, int size) {
        return page(new Page<>(page, size), Wrappers.<PayoutOrder>lambdaQuery()
                .eq(status != null && !status.isBlank(), PayoutOrder::getStatus, status)
                .eq(accountNo != null && !accountNo.isBlank(), PayoutOrder::getPayerAccountNo, accountNo)
                .orderByDesc(PayoutOrder::getSubmittedAt));
    }

    /** 待推进的单子，按受理时间正序。 */
    public List<PayoutOrder> listPending() {
        return list(Wrappers.<PayoutOrder>lambdaQuery()
                .in(PayoutOrder::getStatus, "ACCEPTED", "PROCESSING")
                .orderByAsc(PayoutOrder::getSubmittedAt));
    }
}