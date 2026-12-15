package com.chaibank.deposit.schedule;

import com.chaibank.deposit.service.TimeDepositService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** 定期到期扫描：每分钟看一次到期未处理的存单。 */
@Slf4j
@Component
@RequiredArgsConstructor
public class TimeDepositMatureJob {

    private final TimeDepositService service;

    /** 启动 30 秒后首跑，之后每分钟一次。 */
    @Scheduled(initialDelay = 30000, fixedDelay = 60000)
    public void run() {
        try {
            int n = service.matureDue();
            if (n > 0) {
                log.info("定期到期处理 {} 笔", n);
            }
        } catch (Exception e) {
            log.warn("定期到期处理失败：{}", e.getMessage());
        }
    }
}