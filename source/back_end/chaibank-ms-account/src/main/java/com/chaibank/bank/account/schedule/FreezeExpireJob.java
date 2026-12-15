package com.chaibank.account.schedule;

import com.chaibank.account.service.AccountFreezeService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * 冻结到期扫描：每分钟把到期的冻结登记自动解冻。
 *
 * <p>不靠人记到期日，登记里写了 expire_at 就由这里收尾；
 * 解冻失败的（比如还有别的全额冻结）留到人工处理，不阻断其他登记。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class FreezeExpireJob {

    private final AccountFreezeService freezes;

    /** 启动 20 秒后开始，之后每分钟扫一次。 */
    @Scheduled(initialDelay = 20_000, fixedDelay = 60_000)
    public void expire() {
        try {
            int n = freezes.expireDue();
            if (n > 0) {
                log.info("冻结到期自动解冻 {} 笔", n);
            }
        } catch (RuntimeException e) {
            log.warn("freeze expire failed: {}", e.getMessage());
        }
    }
}