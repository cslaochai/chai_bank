package com.chaibank.transfer.batch.controller;

import com.baomidou.mybatisplus.core.metadata.IPage;
import com.chaibank.common.ApiResult;
import com.chaibank.transfer.batch.dto.BatchParseDTO;
import com.chaibank.transfer.batch.dto.BatchParseRow;
import com.chaibank.transfer.batch.dto.BatchPaymentDTO;
import com.chaibank.transfer.batch.entity.BankBatchPayment;
import com.chaibank.transfer.batch.entity.BankBatchPaymentItem;
import com.chaibank.transfer.batch.service.BatchPaymentService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;

/** 批量代发：录入、解析、复核、明细、回执。 */
@RestController
@RequestMapping("/api/bank/batch-payments")
@RequiredArgsConstructor
public class BatchPaymentController {

    private final BatchPaymentService service;

    /** 录入批次。 */
    @PostMapping
    public ApiResult<BankBatchPayment> create(@Valid @RequestBody BatchPaymentDTO dto) {
        return ApiResult.ok(service.create(dto));
    }

    /** 解析粘贴明细，不落库。 */
    @PostMapping("/parse")
    public ApiResult<List<BatchParseRow>> parse(@RequestBody BatchParseDTO dto) {
        return ApiResult.ok(service.parse(dto));
    }

    /** 批次分页。 */
    @GetMapping
    public ApiResult<IPage<BankBatchPayment>> page(@RequestParam(required = false) String status,
                                                   @RequestParam(required = false) String batchType,
                                                   @RequestParam(defaultValue = "1") int page,
                                                   @RequestParam(defaultValue = "20") int size) {
        return ApiResult.ok(service.page(status, batchType, page, size));
    }

    /** 待复核批次。 */
    @GetMapping("/pending")
    public ApiResult<List<BankBatchPayment>> pending(@RequestParam(defaultValue = "50") int limit) {
        return ApiResult.ok(service.pending(limit));
    }

    /** 概览。 */
    @GetMapping("/summary")
    public ApiResult<Map<String, Object>> summary() {
        return ApiResult.ok(service.summary());
    }

    /** 批次详情。 */
    @GetMapping("/{batchNo}")
    public ApiResult<BankBatchPayment> detail(@PathVariable String batchNo) {
        return ApiResult.ok(service.require(batchNo));
    }

    /** 明细列表。 */
    @GetMapping("/{batchNo}/items")
    public ApiResult<List<BankBatchPaymentItem>> items(@PathVariable String batchNo) {
        return ApiResult.ok(service.items(batchNo));
    }

    /** 复核通过并执行。 */
    @PostMapping("/{batchNo}/approve")
    public ApiResult<BankBatchPayment> approve(@PathVariable String batchNo,
                                               @RequestParam String checker,
                                               @RequestParam(required = false) String comment) {
        return ApiResult.ok(service.approve(batchNo, checker, comment));
    }

    /** 退回整批。 */
    @PostMapping("/{batchNo}/reject")
    public ApiResult<BankBatchPayment> reject(@PathVariable String batchNo,
                                              @RequestParam String checker,
                                              @RequestParam(required = false) String reason) {
        return ApiResult.ok(service.reject(batchNo, checker, reason));
    }

    /** 撤销。 */
    @PostMapping("/{batchNo}/cancel")
    public ApiResult<BankBatchPayment> cancel(@PathVariable String batchNo,
                                              @RequestParam String operator,
                                              @RequestParam(required = false) String reason) {
        return ApiResult.ok(service.cancel(batchNo, operator, reason));
    }

    /** 回执 CSV。 */
    @GetMapping("/{batchNo}/receipt.csv")
    public ResponseEntity<byte[]> receipt(@PathVariable String batchNo) {
        byte[] body = ("\ufeff" + service.receiptCsv(batchNo)).getBytes(StandardCharsets.UTF_8);
        return ResponseEntity.ok()
                .header("Content-Disposition", "attachment; filename=" + batchNo + "-receipt.csv")
                .contentType(MediaType.parseMediaType("text/csv; charset=UTF-8"))
                .body(body);
    }
}