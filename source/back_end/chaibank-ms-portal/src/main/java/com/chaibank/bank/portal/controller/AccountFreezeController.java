package com.chaibank.portal.controller;

import com.chaibank.account.dto.FreezeDTO;
import com.chaibank.account.entity.BankAccountFreeze;
import com.chaibank.account.service.AccountFreezeService;
import com.chaibank.common.ApiResult;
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

/** 账户冻结与止付接口。 */
@RestController
@RequestMapping("/api/bank/freezes")
@RequiredArgsConstructor
public class AccountFreezeController {

    private final AccountFreezeService service;

    /** 冻结登记列表。 */
    @GetMapping
    public ApiResult<List<BankAccountFreeze>> list(@RequestParam(required = false) String accountNo,
                                                   @RequestParam(required = false) String status,
                                                   @RequestParam(required = false) String freezeType) {
        return ApiResult.ok(service.list(accountNo, status, freezeType));
    }

    /** 概览。 */
    @GetMapping("/summary")
    public ApiResult<Map<String, Object>> summary() {
        return ApiResult.ok(service.summary());
    }

    /** 按编号取。 */
    @GetMapping("/{freezeNo}")
    public ApiResult<BankAccountFreeze> detail(@PathVariable String freezeNo) {
        return ApiResult.ok(service.require(freezeNo));
    }

    /** 冻结。 */
    @PostMapping
    public ApiResult<BankAccountFreeze> freeze(@Valid @RequestBody FreezeDTO dto) {
        return ApiResult.ok(service.freeze(dto));
    }

    /** 解冻。 */
    @PostMapping("/{freezeNo}/release")
    public ApiResult<BankAccountFreeze> release(@PathVariable String freezeNo,
                                                @RequestParam String operator,
                                                @RequestParam(required = false) String reason) {
        return ApiResult.ok(service.release(freezeNo, operator, reason));
    }

    /** 手动跑一次到期解冻，调度器每分钟也会跑。 */
    @PostMapping("/expire")
    public ApiResult<Integer> expire() {
        return ApiResult.ok(service.expireDue());
    }
}