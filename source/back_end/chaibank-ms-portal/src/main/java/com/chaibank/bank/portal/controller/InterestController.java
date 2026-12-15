package com.chaibank.portal.controller;

import com.chaibank.common.ApiResult;
import com.chaibank.interest.entity.BankInterestAccrual;
import com.chaibank.interest.service.InterestService;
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
import java.util.Map;

/** 活期计息与结息。 */
@RestController
@RequestMapping("/api/bank/interest")
@RequiredArgsConstructor
public class InterestController {

    private final InterestService interestService;

    /** 概览：待结息合计、账户数、已结息合计、各币种挂牌利率。 */
    @GetMapping("/summary")
    public ApiResult<Map<String, Object>> summary() {
        return ApiResult.ok(interestService.summary());
    }

    /** 账户维度视图：余额、待结息、利率、是否计息。 */
    @GetMapping("/accounts")
    public ApiResult<List<Map<String, Object>>> accounts() {
        return ApiResult.ok(interestService.accountView());
    }

    /** 某账户计提明细。 */
    @GetMapping("/accruals/{accountNo}")
    public ApiResult<List<BankInterestAccrual>> accruals(@PathVariable String accountNo,
                                                         @RequestParam(defaultValue = "60") int limit) {
        return ApiResult.ok(interestService.listAccrual(accountNo, limit));
    }

    /** 计提，日期不传按今天；同一天重复调用只算一次。 */
    @PostMapping("/accrue")
    public ApiResult<Map<String, Object>> accrue(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate bizDate,
            @RequestParam(required = false) String operator) {
        return ApiResult.ok(interestService.accrue(bizDate, operator));
    }

    /** 单户结息。 */
    @PostMapping("/settle/{accountNo}")
    public ApiResult<Map<String, Object>> settle(@PathVariable String accountNo,
                                                 @RequestParam(required = false) String operator) {
        return ApiResult.ok(interestService.settle(accountNo, operator));
    }

    /** 全部待结息账户批量结息。 */
    @PostMapping("/settle-all")
    public ApiResult<Map<String, Object>> settleAll(@RequestParam(required = false) String operator) {
        return ApiResult.ok(interestService.settleAll(operator));
    }
}