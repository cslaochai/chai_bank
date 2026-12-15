package com.chaibank.acquiring.controller;

import com.chaibank.acquiring.entity.BankFileDelivery;
import com.chaibank.acquiring.service.FileDeliveryService;
import com.chaibank.common.ApiResult;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

/** 清算文件投递与回执接口。 */
@RestController
@RequestMapping("/api/bank/settle/deliveries")
@RequiredArgsConstructor
public class FileDeliveryController {

    private final FileDeliveryService deliveries;

    /** 登记某份清算文件的投递。 */
    @PostMapping("/files/{fileNo}")
    public ApiResult<BankFileDelivery> create(@PathVariable String fileNo) {
        return ApiResult.ok(deliveries.createFromSettleFile(fileNo));
    }

    /** 投递清单。 */
    @GetMapping
    public ApiResult<List<BankFileDelivery>> list(@RequestParam(required = false) String status,
                                                  @RequestParam(required = false) String fileType,
                                                  @RequestParam(defaultValue = "50") int limit) {
        return ApiResult.ok(deliveries.list(status, fileType, limit));
    }

    /** 各状态计数。 */
    @GetMapping("/summary")
    public ApiResult<Map<String, Long>> summary() {
        return ApiResult.ok(deliveries.summary());
    }

    /** 投递（模拟 SFTP 上传）。 */
    @PostMapping("/{deliveryNo}/send")
    public ApiResult<BankFileDelivery> send(@PathVariable String deliveryNo) {
        return ApiResult.ok(deliveries.send(deliveryNo));
    }

    /** 对方回执。 */
    @PostMapping("/{deliveryNo}/ack")
    public ApiResult<BankFileDelivery> ack(@PathVariable String deliveryNo) {
        return ApiResult.ok(deliveries.ack(deliveryNo));
    }

    /** 置失败。 */
    @PostMapping("/{deliveryNo}/fail")
    public ApiResult<BankFileDelivery> fail(@PathVariable String deliveryNo,
                                            @RequestParam(required = false) String reason) {
        return ApiResult.ok(deliveries.fail(deliveryNo, reason));
    }

    /** 重投。 */
    @PostMapping("/{deliveryNo}/retry")
    public ApiResult<BankFileDelivery> retry(@PathVariable String deliveryNo) {
        return ApiResult.ok(deliveries.retry(deliveryNo));
    }
}