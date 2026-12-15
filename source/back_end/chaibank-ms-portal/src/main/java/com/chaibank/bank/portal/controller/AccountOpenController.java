package com.chaibank.portal.controller;

import com.chaibank.account.dto.AccountOpenDTO;
import com.chaibank.account.dto.InternalAccountOpenDTO;
import com.chaibank.account.entity.BankAccount;
import com.chaibank.account.service.AccountOpenService;
import com.chaibank.common.ApiResult;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/** 对客开户与关户。 */
@RestController
@RequestMapping("/api/bank")
@RequiredArgsConstructor
public class AccountOpenController {

    private final AccountOpenService accountOpenService;

    /** 客户名下账户。 */
    @GetMapping("/customers/{customerNo}/accounts")
    public ApiResult<List<BankAccount>> byCustomer(@PathVariable String customerNo) {
        return ApiResult.ok(accountOpenService.listByCustomer(customerNo));
    }

    /** 开户。 */
    @PostMapping("/accounts")
    public ApiResult<BankAccount> open(@RequestBody AccountOpenDTO dto) {
        return ApiResult.ok(accountOpenService.open(dto));
    }

    /** 内部户开户：备付金、结算资金池、营运户、商户结算户，挂法人不挂客户。 */
    @PostMapping("/accounts/internal")
    public ApiResult<BankAccount> openInternal(@RequestBody InternalAccountOpenDTO dto) {
        return ApiResult.ok(accountOpenService.openInternal(dto));
    }

    /** 关户，余额必须清零。 */
    @PostMapping("/accounts/{accountNo}/close")
    public ApiResult<BankAccount> close(@PathVariable String accountNo,
                                        @RequestParam(required = false) String reason,
                                        @RequestParam(required = false) String operator) {
        return ApiResult.ok(accountOpenService.close(accountNo, reason, operator));
    }
}