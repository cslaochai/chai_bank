package com.chaibank.transfer.clearing.schedule;

import com.chaibank.transfer.clearing.service.ClearingMessageService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * 清算排队释放调度：每 5 秒尝试一次，把资金到位的报文放行。
 *
 * <p>日间逐笔清算就是这么跑的——报文先进队，账户有钱了自动往前走，
 * 不需要人工干预，也不会因为一次余额不足就把交易判死。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class ClearingQueueScheduler {

    private final ClearingMessageService clearing;

    /** 定时释放排队报文。 */
    @Scheduled(fixedDelayString = "${chaibank.clearing.queue-tick-ms:5000}")
    public void release() {
        try {
            int n = clearing.releaseQueued();
            if (n > 0) {
                log.info("排队释放 {} 笔", n);
            }
        } catch (Exception e) {
            log.warn("排队释放失败：{}", e.getMessage());
        }
    }
}