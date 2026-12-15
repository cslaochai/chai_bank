package com.chaibank.ops.compliance.controller;

import com.chaibank.common.ApiResult;
import com.chaibank.ops.compliance.dto.ReportDTO;
import com.chaibank.ops.compliance.entity.BankRegulatoryReport;
import com.chaibank.ops.compliance.service.ComplianceService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

/** 监管报送接口：清单、汇总、可疑登记、报送与受理。 */
@RestController
@RequestMapping("/api/bank/compliance")
@RequiredArgsConstructor
public class ComplianceController {

    private final ComplianceService compliance;

    /** 报送清单。 */
    @GetMapping("/reports")
    public ApiResult<List<BankRegulatoryReport>> list(@RequestParam(required = false) String type,
                                                      @RequestParam(required = false) String status,
                                                      @RequestParam(required = false) String bizDate,
                                                      @RequestParam(defaultValue = "50") int limit) {
        return ApiResult.ok(compliance.list(type, status, bizDate, limit));
    }

    /** 状态与类型计数、当前阈值。 */
    @GetMapping("/summary")
    public ApiResult<Map<String, Long>> summary() {
        return ApiResult.ok(compliance.summary());
    }

    /** 报送详情。 */
    @GetMapping("/reports/{reportNo}")
    public ApiResult<BankRegulatoryReport> detail(@PathVariable String reportNo) {
        return ApiResult.ok(compliance.require(reportNo));
    }

    /** 登记可疑交易。 */
    @PostMapping("/reports")
    public ApiResult<BankRegulatoryReport> suspicious(@RequestBody ReportDTO dto) {
        return ApiResult.ok(compliance.reportSuspicious(dto));
    }

    /** 报送监管。 */
    @PostMapping("/reports/{reportNo}/submit")
    public ApiResult<BankRegulatoryReport> submit(@PathVariable String reportNo) {
        return ApiResult.ok(compliance.submit(reportNo));
    }

    /** 监管受理。 */
    @PostMapping("/reports/{reportNo}/accept")
    public ApiResult<BankRegulatoryReport> accept(@PathVariable String reportNo) {
        return ApiResult.ok(compliance.accept(reportNo));
    }
}