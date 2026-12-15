package com.chaibank.operator.controller;

import com.chaibank.common.ApiResult;
import com.chaibank.operator.dto.OperatorDTO;
import com.chaibank.operator.entity.BankOperator;
import com.chaibank.operator.entity.BankOperatorAccount;
import com.chaibank.operator.service.OperatorService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

/** 操作员与权限：维护、授权、状态，以及角色字典。 */
@RestController
@RequestMapping("/api/bank/operators")
@RequiredArgsConstructor
public class OperatorController {

    private final OperatorService service;

    /** 操作员列表。 */
    @GetMapping
    public ApiResult<List<BankOperator>> list(@RequestParam(required = false) String role,
                                              @RequestParam(required = false) String status,
                                              @RequestParam(required = false) String orgNo) {
        return ApiResult.ok(service.list(role, status, orgNo));
    }

    /** 概览。 */
    @GetMapping("/summary")
    public ApiResult<Map<String, Object>> summary() {
        return ApiResult.ok(service.summary());
    }

    /** 按登录名查，登录后取自己的权限用。 */
    @GetMapping("/by-login/{loginName}")
    public ApiResult<BankOperator> byLogin(@PathVariable String loginName) {
        return ApiResult.ok(service.find(loginName));
    }

    /** 新增操作员。 */
    @PostMapping
    public ApiResult<BankOperator> create(@Valid @RequestBody OperatorDTO dto) {
        return ApiResult.ok(service.create(dto));
    }

    /** 改角色、限额、状态。 */
    @PutMapping("/{opNo}")
    public ApiResult<BankOperator> update(@PathVariable String opNo, @RequestBody OperatorDTO dto) {
        return ApiResult.ok(service.update(opNo, dto));
    }

    /** 启停 / 锁定。 */
    @PostMapping("/{opNo}/status")
    public ApiResult<BankOperator> status(@PathVariable String opNo, @RequestParam String value) {
        return ApiResult.ok(service.setStatus(opNo, value));
    }

    /** 删除操作员及授权，仅供演示清理测试账号。 */
    @DeleteMapping("/{opNo}")
    public ApiResult<Void> remove(@PathVariable String opNo) {
        service.remove(opNo);
        return ApiResult.ok(null);
    }

    /** 重置口令。 */
    @PostMapping("/{opNo}/password")
    public ApiResult<Void> password(@PathVariable String opNo, @RequestParam String value) {
        service.setPassword(opNo, value);
        return ApiResult.ok(null);
    }

    /** 授权账户列表。 */
    @GetMapping("/{opNo}/accounts")
    public ApiResult<List<BankOperatorAccount>> accounts(@PathVariable String opNo) {
        return ApiResult.ok(service.accountsOf(opNo));
    }

    /** 整体重置授权账户。 */
    @PostMapping("/{opNo}/accounts")
    public ApiResult<List<BankOperatorAccount>> bind(@PathVariable String opNo,
                                                     @RequestBody List<String> accountNos,
                                                     @RequestParam(defaultValue = "true") boolean canPay) {
        return ApiResult.ok(service.bind(opNo, accountNos, canPay));
    }
}