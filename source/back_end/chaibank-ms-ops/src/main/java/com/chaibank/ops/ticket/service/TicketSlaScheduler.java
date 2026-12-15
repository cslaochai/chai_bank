package com.chaibank.ops.ticket.service;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * 工单 SLA 巡检：每分钟扫一次，把过了答复时限的工单打上超期标记。
 *
 * <p>只打标不动状态，便于运营按「超期」筛出来优先处理；打标动作写日志，便于回溯。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class TicketSlaScheduler {

    private final TicketService tickets;

    /** 每分钟巡检一次。 */
    @Scheduled(fixedDelay = 60_000L, initialDelay = 30_000L)
    public void scan() {
        try {
            int n = tickets.escalateOverdue();
            if (n > 0) {
                log.info("工单 SLA 巡检：本轮标记超期 {} 笔", n);
            }
        } catch (Exception e) {
            log.warn("工单 SLA 巡检失败：{}", e.getMessage());
        }
    }
}