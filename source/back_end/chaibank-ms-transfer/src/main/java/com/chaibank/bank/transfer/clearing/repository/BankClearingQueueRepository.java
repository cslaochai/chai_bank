package com.chaibank.transfer.clearing.repository;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.chaibank.transfer.clearing.entity.BankClearingQueue;
import com.chaibank.transfer.clearing.mapper.BankClearingQueueMapper;
import org.springframework.stereotype.Repository;

import java.util.List;

/** 清算排队仓储。 */
@Repository
public class BankClearingQueueRepository extends ServiceImpl<BankClearingQueueMapper, BankClearingQueue> {

    /** 排在前面的待释放报文，按入队顺序。 */
    public List<BankClearingQueue> listQueued(int limit) {
        return list(Wrappers.<BankClearingQueue>lambdaQuery()
                .eq(BankClearingQueue::getStatus, "QUEUED")
                .orderByAsc(BankClearingQueue::getId)
                .last("limit " + Math.min(Math.max(limit, 1), 200)));
    }

    /** 最近队列记录。 */
    public List<BankClearingQueue> listRecent(int limit) {
        return list(Wrappers.<BankClearingQueue>lambdaQuery()
                .orderByDesc(BankClearingQueue::getId)
                .last("limit " + Math.min(Math.max(limit, 1), 200)));
    }
}