package com.chaibank.loan.schedule;

import com.chaibank.loan.service.LoanService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.util.Map;

/** 到期扫逾期：每小时跑一次。 */
@Component
@Slf4j
@RequiredArgsConstructor
public class LoanOverdueJob {

    private final LoanService loanService;

    /** 扫一遍过期未还的借据。 */
    @Scheduled(initialDelay = 45000, fixedDelay = 3600000)
    public void run() {
        try {
            Map<String, Object> r = loanService.markOverdue();
            Object n = r.get("marked");
            if (n != null && Integer.parseInt(String.valueOf(n)) > 0) {
                log.info("逾期扫描：本次转逾期 {} 笔", n);
            }
        } catch (RuntimeException e) {
            log.warn("逾期扫描失败：{}", e.getMessage());
        }
    }
}