package com.chaibank.interest.schedule;

import com.chaibank.interest.service.InterestService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.util.Map;

/** 活期计息日结：每天固定时点计提当日利息并结息。 */
@Component
@Slf4j
@RequiredArgsConstructor
public class InterestDailyJob {

    private final InterestService interestService;

    /** 计提 + 结息；时间点由 cron 配置，默认每天 23:50。 */
    @Scheduled(cron = "${chaibank.interest.settle-cron:0 50 23 * * ?}")
    public void run() {
        try {
            Map<String, Object> r = interestService.dailyRun();
            log.info("活期计息日结完成：{}", r);
        } catch (RuntimeException e) {
            log.warn("活期计息日结失败：{}", e.getMessage());
        }
    }
}