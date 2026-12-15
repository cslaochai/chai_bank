package com.chaibank.portal.controller;

import com.chaibank.common.ApiResult;
import com.chaibank.rate.dto.RateAgreementDTO;
import com.chaibank.rate.dto.RateProductDTO;
import com.chaibank.rate.entity.BankAccountRate;
import com.chaibank.rate.entity.BankRateProduct;
import com.chaibank.rate.service.AccountRateService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;

/** 账户利率：档位维护、账户签约解约、执行利率查询。 */
@RestController
@RequestMapping("/api/bank/rates")
@RequiredArgsConstructor
public class AccountRateController {

    private final AccountRateService rateService;

    /** 概览：档位与协议数量、协议平均利率、币种挂牌。 */
    @GetMapping("/summary")
    public ApiResult<Map<String, Object>> summary() {
        return ApiResult.ok(rateService.overview());
    }

    /** 档位列表，带每个档位挂了几份生效协议。 */
    @GetMapping("/products")
    public ApiResult<Map<String, Object>> products() {
        return ApiResult.ok(rateService.listProducts());
    }

    /** 新建档位。 */
    @PostMapping("/products")
    public ApiResult<BankRateProduct> createProduct(@Valid @RequestBody RateProductDTO dto) {
        return ApiResult.ok(rateService.createProduct(dto));
    }

    /** 改档位。 */
    @PutMapping("/products/{productCode}")
    public ApiResult<BankRateProduct> updateProduct(@PathVariable String productCode,
                                                    @Valid @RequestBody RateProductDTO dto) {
        return ApiResult.ok(rateService.updateProduct(productCode, dto));
    }

    /** 启停档位。 */
    @PostMapping("/products/{productCode}/status")
    public ApiResult<BankRateProduct> toggleProduct(@PathVariable String productCode,
                                                    @RequestParam String value) {
        return ApiResult.ok(rateService.toggleProduct(productCode, value));
    }

    /** 协议列表，可按账户过滤。 */
    @GetMapping("/agreements")
    public ApiResult<List<BankAccountRate>> agreements(@RequestParam(required = false) String accountNo) {
        return ApiResult.ok(rateService.listAgreements(accountNo));
    }

    /** 签约。 */
    @PostMapping("/agreements")
    public ApiResult<BankAccountRate> sign(@Valid @RequestBody RateAgreementDTO dto) {
        return ApiResult.ok(rateService.sign(dto));
    }

    /** 解约。 */
    @PostMapping("/agreements/{agreementNo}/terminate")
    public ApiResult<BankAccountRate> terminate(@PathVariable String agreementNo,
                                                @RequestParam(required = false) String operator,
                                                @RequestParam(required = false) String reason) {
        return ApiResult.ok(rateService.terminate(agreementNo, operator, reason));
    }

    /** 某账户在指定日期的执行利率，含来源。 */
    @GetMapping("/accounts/{accountNo}/effective")
    public ApiResult<Map<String, Object>> effective(@PathVariable String accountNo,
                                                    @RequestParam(required = false)
                                                    @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date) {
        return ApiResult.ok(rateService.effectiveRate(accountNo, date));
    }
}