package com.csb.bank.account.schedule;

import com.csb.bank.account.service.LedgerService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * 记账补录任务：每 10 秒扫一次没分录的流水。
 *
 * <p>用异步补记而不是在业务方法里同步写分录，是为了不让记账失败把入账事务拖崩；
 * 账务只滞后几秒，日终前一定补平。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class LedgerPostingJob {

    private final LedgerService ledger;

    /** 启动 12 秒后开始，之后每 10 秒补一批。 */
    @Scheduled(initialDelay = 12_000, fixedDelay = 10_000)
    public void post() {
        try {
            ledger.postPending(300);
        } catch (RuntimeException e) {
            log.warn("ledger posting failed: {}", e.getMessage());
        }
    }
}