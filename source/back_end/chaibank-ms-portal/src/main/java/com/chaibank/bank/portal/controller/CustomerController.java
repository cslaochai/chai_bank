package com.chaibank.portal.controller;

import com.chaibank.common.ApiResult;
import com.chaibank.customer.dto.CustomerDTO;
import com.chaibank.customer.entity.BankCustomer;
import com.chaibank.customer.service.CustomerService;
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

/** 客户主档。 */
@RestController
@RequestMapping("/api/bank")
@RequiredArgsConstructor
public class CustomerController {

    private final CustomerService customerService;

    /** 列表，支持名称 / 客户号 / 证件号模糊。 */
    @GetMapping("/customers")
    public ApiResult<List<BankCustomer>> list(@RequestParam(required = false) String keyword,
                                              @RequestParam(required = false) String type,
                                              @RequestParam(required = false) String status) {
        return ApiResult.ok(customerService.list(keyword, type, status));
    }

    /** 概览。 */
    @GetMapping("/customers/summary")
    public ApiResult<Map<String, Object>> summary() {
        return ApiResult.ok(customerService.summary());
    }

    /** 一户视图：客户、账户、授信、在贷、持仓与 KYC 剩余天数。 */
    @GetMapping("/customers/{customerNo}")
    public ApiResult<Map<String, Object>> detail(@PathVariable String customerNo) {
        return ApiResult.ok(customerService.detail(customerNo));
    }

    /** 建档。 */
    @PostMapping("/customers")
    public ApiResult<BankCustomer> create(@RequestBody CustomerDTO dto) {
        return ApiResult.ok(customerService.create(dto));
    }

    /** 维护，证件与客户号不可改。 */
    @PostMapping("/customers/{customerNo}")
    public ApiResult<BankCustomer> update(@PathVariable String customerNo, @RequestBody CustomerDTO dto) {
        return ApiResult.ok(customerService.update(customerNo, dto));
    }

    /** 冻结 / 恢复 / 销户。 */
    @PostMapping("/customers/{customerNo}/status")
    public ApiResult<BankCustomer> changeStatus(@PathVariable String customerNo, @RequestParam String status) {
        return ApiResult.ok(customerService.changeStatus(customerNo, status));
    }
}