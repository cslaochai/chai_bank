package com.chaibank.transfer.netting.controller;

import com.chaibank.common.ApiResult;
import com.chaibank.transfer.netting.entity.BankNettingBatch;
import com.chaibank.transfer.netting.entity.BankNettingItem;
import com.chaibank.transfer.netting.service.NettingService;
import com.chaibank.transfer.netting.vo.NettingRunVO;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;
import java.util.List;

/** 多边净额轧差接口：跑批、批次查询、结算确认。 */
@RestController
@RequestMapping("/api/bank/netting")
@RequiredArgsConstructor
public class NettingController {

    private final NettingService netting;

    /** 最近轧差批次。 */
    @GetMapping("/batches")
    public ApiResult<List<BankNettingBatch>> batches(@RequestParam(defaultValue = "20") int limit) {
        return ApiResult.ok(netting.latest(limit));
    }

    /** 批次详情。 */
    @GetMapping("/batches/{batchNo}")
    public ApiResult<BankNettingBatch> detail(@PathVariable String batchNo) {
        return ApiResult.ok(netting.require(batchNo));
    }

    /** 批次成员净额。 */
    @GetMapping("/batches/{batchNo}/items")
    public ApiResult<List<BankNettingItem>> items(@PathVariable String batchNo) {
        return ApiResult.ok(netting.itemsOf(batchNo));
    }

    /** 跑一次日终轧差。 */
    @PostMapping("/run")
    public ApiResult<NettingRunVO> run(
            @RequestParam(defaultValue = "CNY") String currency,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate bizDate) {
        return ApiResult.ok(netting.run(currency, bizDate));
    }

    /** 确认结算。 */
    @PostMapping("/batches/{batchNo}/settle")
    public ApiResult<BankNettingBatch> settle(@PathVariable String batchNo) {
        return ApiResult.ok(netting.settle(batchNo));
    }
}
