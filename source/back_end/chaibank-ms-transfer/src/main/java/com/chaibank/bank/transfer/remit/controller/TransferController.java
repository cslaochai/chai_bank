package com.chaibank.transfer.remit.controller;

import com.baomidou.mybatisplus.core.metadata.IPage;
import com.chaibank.common.ApiResult;
import com.chaibank.transfer.remit.dto.PayeeDTO;
import com.chaibank.transfer.remit.dto.TransferDTO;
import com.chaibank.transfer.remit.entity.BankPayee;
import com.chaibank.transfer.remit.entity.BankTransferApproval;
import com.chaibank.transfer.remit.entity.BankTransferOrder;
import com.chaibank.transfer.remit.service.PayeeService;
import com.chaibank.transfer.remit.service.TransferService;
import jakarta.validation.Valid;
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

/**
 * 转账与收款人：录入、复核、退回、撤销、收款人簿维护。
 *
 * <p>写接口都在这里，网银页面只做调用；复核人与录入人的分离在服务里强制。
 */
@RestController
@RequestMapping("/api/bank")
@RequiredArgsConstructor
public class TransferController {

    private final TransferService transfers;
    private final PayeeService payees;

    /** 录入转账指令，返回是否待复核。 */
    @PostMapping("/transfers")
    public ApiResult<BankTransferOrder> submit(@Valid @RequestBody TransferDTO dto) {
        return ApiResult.ok(transfers.submit(dto));
    }

    /** 分页查指令。 */
    @GetMapping("/transfers")
    public ApiResult<IPage<BankTransferOrder>> page(@RequestParam(required = false) String status,
                                                    @RequestParam(required = false) String transferType,
                                                    @RequestParam(required = false) String payerAccountNo,
                                                    @RequestParam(defaultValue = "1") int page,
                                                    @RequestParam(defaultValue = "20") int size) {
        return ApiResult.ok(transfers.page(status, transferType, payerAccountNo, page, size));
    }

    /** 待复核列表。 */
    @GetMapping("/transfers/pending")
    public ApiResult<List<BankTransferOrder>> pending(@RequestParam(defaultValue = "50") int limit) {
        return ApiResult.ok(transfers.pending(limit));
    }

    /** 概览。 */
    @GetMapping("/transfers/summary")
    public ApiResult<Map<String, Object>> summary() {
        return ApiResult.ok(transfers.summary());
    }

    /** 单笔详情。 */
    @GetMapping("/transfers/{transferNo}")
    public ApiResult<BankTransferOrder> detail(@PathVariable String transferNo) {
        return ApiResult.ok(transfers.require(transferNo));
    }

    /** 复核留痕。 */
    @GetMapping("/transfers/{transferNo}/history")
    public ApiResult<List<BankTransferApproval>> history(@PathVariable String transferNo) {
        return ApiResult.ok(transfers.history(transferNo));
    }

    /** 复核通过并执行。 */
    @PostMapping("/transfers/{transferNo}/approve")
    public ApiResult<BankTransferOrder> approve(@PathVariable String transferNo,
                                                @RequestParam String checker,
                                                @RequestParam(required = false) String comment) {
        return ApiResult.ok(transfers.approve(transferNo, checker, comment));
    }

    /** 复核退回。 */
    @PostMapping("/transfers/{transferNo}/reject")
    public ApiResult<BankTransferOrder> reject(@PathVariable String transferNo,
                                               @RequestParam String checker,
                                               @RequestParam(required = false) String reason) {
        return ApiResult.ok(transfers.reject(transferNo, checker, reason));
    }

    /** 录入人撤销。 */
    @PostMapping("/transfers/{transferNo}/cancel")
    public ApiResult<BankTransferOrder> cancel(@PathVariable String transferNo,
                                              @RequestParam String operator,
                                              @RequestParam(required = false) String reason) {
        return ApiResult.ok(transfers.cancel(transferNo, operator, reason));
    }

    /** 收款人列表，可按法人与关键字过滤。 */
    @GetMapping("/payees")
    public ApiResult<List<BankPayee>> payeeList(@RequestParam(required = false) String orgNo,
                                                @RequestParam(required = false) String keyword) {
        return ApiResult.ok(payees.list(orgNo, keyword));
    }

    /** 新增收款人。 */
    @PostMapping("/payees")
    public ApiResult<BankPayee> createPayee(@Valid @RequestBody PayeeDTO dto) {
        return ApiResult.ok(payees.create(dto));
    }

    /** 启用/停用收款人。 */
    @PostMapping("/payees/{payeeNo}/status")
    public ApiResult<BankPayee> payeeStatus(@PathVariable String payeeNo, @RequestParam String value) {
        return ApiResult.ok(payees.setStatus(payeeNo, value));
    }
}