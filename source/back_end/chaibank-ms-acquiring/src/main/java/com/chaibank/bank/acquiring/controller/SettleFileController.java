package com.chaibank.acquiring.controller;

import com.chaibank.acquiring.entity.BankSettleFile;
import com.chaibank.acquiring.service.VssSettleService;
import com.chaibank.common.ApiResult;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 卡组织清算文件接口。
 *
 * <p>由卡组织侧下发，收单行据此入备付金并做逐笔勾对；支持按日重跑覆盖。
 */
@RestController
@RequestMapping("/api/bank/settle")
public class SettleFileController {

    private final VssSettleService service;

    public SettleFileController(VssSettleService service) {
        this.service = service;
    }

    /**
     * 生成清算文件。
     *
     * @param orgNo    法人号，默认 CHB-CN
     * @param bizDate  业务日期，默认当天
     * @param currency 币种，默认 CNY
     * @param force    true 表示重出当日更正版（版本号 +1，旧版置 SUPERSEDED）
     * @return 文件登记信息（不含全文，避免响应过大）
     */
    @PostMapping("/files")
    public ApiResult<Map<String, Object>> generate(
            @RequestParam(required = false) String orgNo,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate bizDate,
            @RequestParam(required = false) String currency,
            @RequestParam(defaultValue = "false") boolean force) {
        BankSettleFile f = service.generate(orgNo, bizDate, currency, force);
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("fileNo", f.getFileNo());
        data.put("orgNo", f.getOrgNo());
        data.put("bizDate", f.getBizDate().toString());
        data.put("currency", f.getCurrency());
        data.put("cardBrand", f.getCardBrand());
        data.put("batchNo", f.getBatchNo());
        data.put("revision", f.getRevision());
        data.put("recordCount", f.getRecordCount());
        data.put("creditMinor", f.getCreditMinor());
        data.put("debitMinor", f.getDebitMinor());
        data.put("netMinor", f.getNetMinor());
        data.put("checksum", f.getChecksum());
        data.put("status", f.getStatus());
        return ApiResult.ok(data);
    }

    /** 最近清算文件列表。 */
    @GetMapping("/files")
    public ApiResult<List<BankSettleFile>> list(@RequestParam(required = false) String orgNo,
                                                @RequestParam(defaultValue = "20") int limit) {
        return ApiResult.ok(service.list(orgNo, limit));
    }

    /** 取某份文件的全文。 */
    @GetMapping("/files/{fileNo}/content")
    public ApiResult<Map<String, Object>> content(@PathVariable String fileNo) {
        BankSettleFile f = service.require(fileNo);
        return ApiResult.ok(Map.of(
                "fileNo", f.getFileNo(),
                "checksum", f.getChecksum(),
                "recordCount", f.getRecordCount(),
                "content", f.getContent()));
    }
}