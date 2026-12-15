package com.chaibank.ops.compliance.service;

import com.chaibank.common.BizException;
import com.chaibank.common.Enums;
import com.chaibank.common.IdGen;
import com.chaibank.ops.businessdate.service.BusinessDateService;
import com.chaibank.ops.compliance.dto.ReportDTO;
import com.chaibank.ops.compliance.entity.BankRegulatoryReport;
import com.chaibank.ops.compliance.repository.BankRegulatoryReportRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 监管报送：达到阈值的大额交易自动生成待报记录，可疑交易人工登记。
 *
 * <p>阈值取 {@code chaibank.compliance.large-threshold-minor}（默认 200 万元），只做「生成 + 报送状态」，
 * 不对接真实监管通道；同一来源单号同类型只报一次，避免重复报文。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ComplianceService {

    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("yyyyMMdd");

    private final BankRegulatoryReportRepository reports;
    private final BusinessDateService dates;

    /** 大额阈值（分）。 */
    @Value("${chaibank.compliance.large-threshold-minor:200000000}")
    private long largeThresholdMinor;

    /** 条件查询。 */
    public List<BankRegulatoryReport> list(String type, String status, String bizDate, int limit) {
        LocalDate day = bizDate == null || bizDate.isBlank() ? null : LocalDate.parse(bizDate);
        return reports.search(type, status, day, limit);
    }

    /** 各状态与类型计数。 */
    public Map<String, Long> summary() {
        Map<String, Long> m = new LinkedHashMap<>();
        for (Enums.ReportStatus s : Enums.ReportStatus.values()) {
            m.put(s.name(), reports.countByStatus(s.name()));
        }
        for (Enums.ReportType t : Enums.ReportType.values()) {
            m.put(t.name(), reports.countByType(t.name()));
        }
        m.put("THRESHOLD_MINOR", largeThresholdMinor);
        return m;
    }

    /**
     * 大额自动报送：金额达到阈值且同来源未报过才落一条待报记录。
     *
     * @param refType      CLEARING / CARD_AUTH
     * @param refNo        来源单号
     * @param accountNo    本方账号
     * @param counterparty 对手方
     * @param amountMinor  金额（分）
     * @param currency     币种
     * @return 新记录；未达阈值或重复返回 null
     */
    @Transactional
    public BankRegulatoryReport reportLarge(String refType, String refNo, String accountNo, String counterparty,
                                            Long amountMinor, String currency) {
        if (amountMinor == null || amountMinor < largeThresholdMinor) {
            return null;
        }
        if (refNo != null && reports.exists(Enums.ReportType.LARGE.name(), refNo)) {
            return null;
        }
        BankRegulatoryReport r = base(Enums.ReportType.LARGE.name(), refType, refNo, accountNo, counterparty, amountMinor, currency);
        r.setThresholdMinor(largeThresholdMinor);
        r.setRemark("单笔达到大额报送阈值");
        reports.save(r);
        log.info("大额报送生成 {} {} {} 分", r.getReportNo(), refType, amountMinor);
        return r;
    }

    /**
     * 人工登记可疑交易。
     *
     * @param dto 登记要素
     * @return 新记录
     */
    @Transactional
    public BankRegulatoryReport reportSuspicious(ReportDTO dto) {
        if (dto.remark() == null || dto.remark().isBlank()) {
            throw new BizException("可疑报送要写可疑点描述");
        }
        BankRegulatoryReport r = base(Enums.ReportType.SUSPICIOUS.name(), dto.refNo() == null || dto.refNo().isBlank() ? "MANUAL" : "CLEARING",
                dto.refNo(), dto.accountNo(), dto.counterparty(),
                dto.amountMinor() == null ? 0L : dto.amountMinor(),
                dto.currency() == null || dto.currency().isBlank() ? "CNY" : dto.currency());
        r.setRemark(dto.remark());
        reports.save(r);
        log.info("可疑报送登记 {} 金额 {} 分", r.getReportNo(), r.getAmountMinor());
        return r;
    }

    /** 报送监管：PENDING → SUBMITTED。 */
    @Transactional
    public BankRegulatoryReport submit(String reportNo) {
        BankRegulatoryReport r = require(reportNo);
        if (!Enums.ReportStatus.PENDING.name().equals(r.getStatus())) {
            throw new BizException("只有待报状态的记录可以报送：" + reportNo);
        }
        r.setStatus(Enums.ReportStatus.SUBMITTED.name());
        r.setSubmittedAt(LocalDateTime.now());
        r.setUpdatedAt(LocalDateTime.now());
        reports.updateById(r);
        return r;
    }

    /** 监管受理：SUBMITTED → ACCEPTED。 */
    @Transactional
    public BankRegulatoryReport accept(String reportNo) {
        BankRegulatoryReport r = require(reportNo);
        if (!Enums.ReportStatus.SUBMITTED.name().equals(r.getStatus())) {
            throw new BizException("只有已报状态的记录可以受理：" + reportNo);
        }
        r.setStatus(Enums.ReportStatus.ACCEPTED.name());
        r.setUpdatedAt(LocalDateTime.now());
        reports.updateById(r);
        return r;
    }

    /** 同类型同来源是否已报过。 */
    public boolean exists(String type, String refNo) {
        return reports.exists(type, refNo);
    }

    /** 按编号取，取不到抛业务异常。 */
    public BankRegulatoryReport require(String reportNo) {
        BankRegulatoryReport r = reports.findByNo(reportNo);
        if (r == null) {
            throw new BizException("报送记录不存在：" + reportNo);
        }
        return r;
    }

    /** 公共字段填装。 */
    private BankRegulatoryReport base(String type, String refType, String refNo, String accountNo,
                                      String counterparty, Long amountMinor, String currency) {
        BankRegulatoryReport r = new BankRegulatoryReport();
        r.setReportNo(IdGen.next("RP"));
        r.setReportType(type);
        r.setBizDate(bizDate());
        r.setRefType(refType);
        r.setRefNo(refNo);
        r.setAccountNo(accountNo);
        r.setCounterparty(counterparty);
        r.setAmountMinor(amountMinor);
        r.setCurrency(currency == null || currency.isBlank() ? "CNY" : currency);
        r.setStatus(Enums.ReportStatus.PENDING.name());
        r.setCreatedAt(LocalDateTime.now());
        r.setUpdatedAt(LocalDateTime.now());
        return r;
    }

    /** 营业日，取不到退自然日。 */
    private LocalDate bizDate() {
        try {
            return LocalDate.parse(dates.currentDate());
        } catch (RuntimeException e) {
            return LocalDate.now();
        }
    }
}