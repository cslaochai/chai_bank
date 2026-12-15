package com.chaibank.transfer.clearing.service;

import com.chaibank.common.Enums;
import com.chaibank.ops.compliance.dto.ReportDTO;
import com.chaibank.ops.compliance.entity.BankRegulatoryReport;
import com.chaibank.ops.compliance.service.ComplianceService;
import com.chaibank.transfer.clearing.entity.BankClearingMessage;
import com.chaibank.transfer.clearing.repository.BankClearingMessageRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * 反洗钱规则：把「同一天、同一付款账号、多笔都够不着大额阈值」的汇款认成疑似拆分。
 *
 * <p>规则口径：营业日内该付款账号 `ACSC` 的 pacs.008 笔数 ≥ `split-count`（默认 5），
 * 且每笔都低于大额阈值、合计达到阈值，即生成一条可疑待报记录。同一账号同一天只报一次，
 * 靠 `refNo = AML + 日期 + 账号后四位` 去重。这是仿真里最小可行的规则引擎，生产应接规则平台。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class AmlRuleService {

    private final BankClearingMessageRepository messages;
    private final ComplianceService compliance;

    /** 触发拆分判定的最少笔数。 */
    @Value("${chaibank.compliance.split-count:5}")
    private int splitCount;

    /** 大额阈值，与报送口径一致。 */
    @Value("${chaibank.compliance.large-threshold-minor:200000000}")
    private long largeThresholdMinor;

    /**
     * 扫描当日清算报文，命中拆分规则的登记可疑报送。
     *
     * @param bizDate 营业日，为空取今天
     * @return 本轮新登记笔数
     */
    public int scan(LocalDate bizDate) {
        LocalDate day = bizDate == null ? LocalDate.now() : bizDate;
        List<BankClearingMessage> today = messages.listByBizDate(day).stream()
                .filter(m -> Enums.MessageType.PACS_008.code().equals(m.getMsgType())
                        && Enums.ClearingStatus.ACSC.name().equals(m.getStatus()))
                .filter(m -> m.getAmountMinor() != null && m.getAmountMinor() < largeThresholdMinor)
                .toList();
        Map<String, List<BankClearingMessage>> byDebtor = today.stream()
                .filter(m -> m.getDebtorAccount() != null)
                .collect(Collectors.groupingBy(BankClearingMessage::getDebtorAccount));

        int created = 0;
        for (Map.Entry<String, List<BankClearingMessage>> e : byDebtor.entrySet()) {
            List<BankClearingMessage> list = e.getValue();
            long total = list.stream().mapToLong(BankClearingMessage::getAmountMinor).sum();
            if (list.size() < splitCount || total < largeThresholdMinor) {
                continue;
            }
            String account = e.getKey();
            String refNo = "AML" + day.toString().replace("-", "")
                    + account.substring(Math.max(0, account.length() - 4));
            if (compliance.exists(Enums.ReportType.SUSPICIOUS.name(), refNo)) {
                continue;
            }
            BankRegulatoryReport r = compliance.reportSuspicious(new ReportDTO(account,
                    list.get(0).getCreditorName(), total, list.get(0).getCurrency(), refNo,
                    String.format("疑似拆分汇款：当日 %d 笔均低于大额阈值，合计 %d 分", list.size(), total)));
            created++;
            log.info("反洗钱规则命中拆分 {} 笔合计 {} 分，报送 {}", list.size(), total, r.getReportNo());
        }
        return created;
    }

    /** 每小时扫一次当天，演示环境也够用。 */
    @Scheduled(fixedDelay = 3_600_000L, initialDelay = 120_000L)
    public void hourly() {
        try {
            scan(LocalDate.now());
        } catch (Exception e) {
            log.warn("反洗钱规则巡检失败：{}", e.getMessage());
        }
    }
}