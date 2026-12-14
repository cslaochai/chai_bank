package com.csb.bank.transfer.schedule;

import com.csb.bank.transfer.service.PayoutService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * 出款推进：真实银行由核心系统异步回执驱动，这里用定时器模拟「处理中 → 到账/退汇」。
 * 固定间隔取自配置，演示环境 3 秒一跳。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class PayoutScheduler {

    private final PayoutService payouts;

    /** 按配置间隔推进待处理出款。 */
    @Scheduled(fixedDelayString = "${chaibank.payout-tick-ms:3000}")
    public void tick() {
        try {
            payouts.advance();
        } catch (Exception e) {
            log.warn("出款推进失败：{}", e.getMessage());
        }
    }
}