package com.chaibank.transfer.batch.service;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * 批量代发策略：明细条数、单笔与整批上限，全部可配。
 *
 * <p>整批免复核阈值沿用转账的 `chaibank.transfer.approval-threshold-minor`。
 */
@Component
public class BatchPolicy {

    @Value("${chaibank.batch.max-items:500}")
    private int maxItems;

    @Value("${chaibank.batch.single-item-limit-minor:20000000}")
    private long singleItemLimitMinor;

    @Value("${chaibank.batch.total-limit-minor:2000000000}")
    private long totalLimitMinor;

    /** 单批最多多少条明细。 */
    public int maxItems() {
        return maxItems;
    }

    /** 单条明细上限（分）。 */
    public long singleItemLimit() {
        return singleItemLimitMinor;
    }

    /** 整批合计上限（分）。 */
    public long totalLimit() {
        return totalLimitMinor;
    }
}