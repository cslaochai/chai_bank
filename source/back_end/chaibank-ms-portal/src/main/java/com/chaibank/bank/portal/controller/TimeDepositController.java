package com.chaibank.portal.controller;

import com.chaibank.common.ApiResult;
import com.chaibank.deposit.dto.TimeDepositDTO;
import com.chaibank.deposit.entity.BankDepositRate;
import com.chaibank.deposit.entity.BankTimeDeposit;
import com.chaibank.deposit.service.TimeDepositService;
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

/** 对公定期存款接口：利率档、存单、开立与支取。 */
@RestController
@RequestMapping("/api/bank/time-deposits")
@RequiredArgsConstructor
public class TimeDepositController {

    private final TimeDepositService service;

    /** 在售利率档。 */
    @GetMapping("/rates")
    public ApiResult<List<BankDepositRate>> rates() {
        return ApiResult.ok(service.rates());
    }

    /** 全部利率档，含停售。 */
    @GetMapping("/rates/all")
    public ApiResult<List<BankDepositRate>> allRates() {
        return ApiResult.ok(service.allRates());
    }

    /** 存单列表。 */
    @GetMapping
    public ApiResult<List<BankTimeDeposit>> list(@RequestParam(required = false) String status,
                                                 @RequestParam(required = false) String accountNo,
                                                 @RequestParam(defaultValue = "100") int limit) {
        return ApiResult.ok(service.list(status, accountNo, limit));
    }

    /** 概览。 */
    @GetMapping("/summary")
    public ApiResult<Map<String, Object>> summary() {
        return ApiResult.ok(service.summary());
    }

    /** 开立。 */
    @PostMapping
    public ApiResult<BankTimeDeposit> open(@Valid @RequestBody TimeDepositDTO dto) {
        return ApiResult.ok(service.open(dto));
    }

    /** 支取（含提前支取）。 */
    @PostMapping("/{depositNo}/withdraw")
    public ApiResult<BankTimeDeposit> withdraw(@PathVariable String depositNo,
                                               @RequestParam String operator,
                                               @RequestParam(required = false) String remark) {
        return ApiResult.ok(service.withdraw(depositNo, operator, remark));
    }

    /** 手动跑到期处理，调度器每分钟也会跑一次。 */
    @PostMapping("/mature")
    public ApiResult<Integer> mature() {
        return ApiResult.ok(service.matureDue());
    }

    /** 演示与验收专用：把存单日期往前回拨，用来造已到期存单。 */
    @PostMapping("/{depositNo}/backdate")
    public ApiResult<BankTimeDeposit> backdate(@PathVariable String depositNo,
                                               @RequestParam(defaultValue = "100") int days) {
        return ApiResult.ok(service.backdate(depositNo, days));
    }
}