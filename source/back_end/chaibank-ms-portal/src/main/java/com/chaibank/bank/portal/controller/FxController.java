package com.chaibank.portal.controller;

import com.chaibank.common.ApiResult;
import com.chaibank.fx.dto.FxDealDTO;
import com.chaibank.fx.entity.BankFxDeal;
import com.chaibank.fx.entity.BankFxRate;
import com.chaibank.fx.service.FxService;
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

/** 结售汇接口：牌价、成交、汇总。 */
@RestController
@RequestMapping("/api/bank/fx")
@RequiredArgsConstructor
public class FxController {

    private final FxService service;

    /** 各币对最新牌价。 */
    @GetMapping("/rates")
    public ApiResult<List<BankFxRate>> rates() {
        return ApiResult.ok(service.rates());
    }

    /** 某币对历史牌价。 */
    @GetMapping("/rates/{pairCode}/history")
    public ApiResult<List<BankFxRate>> history(@PathVariable String pairCode,
                                               @RequestParam(defaultValue = "30") int limit) {
        return ApiResult.ok(service.history(pairCode.replace('-', '/'), limit));
    }

    /** 成交列表。 */
    @GetMapping("/deals")
    public ApiResult<List<BankFxDeal>> deals(@RequestParam(required = false) String dealType,
                                             @RequestParam(defaultValue = "100") int limit) {
        return ApiResult.ok(service.list(dealType, limit));
    }

    /** 当日成交汇总。 */
    @GetMapping("/summary")
    public ApiResult<Map<String, Object>> summary() {
        return ApiResult.ok(service.summary());
    }

    /** 结售汇口径配置。 */
    @GetMapping("/config")
    public ApiResult<Map<String, Object>> config() {
        return ApiResult.ok(service.config());
    }

    /** 结汇或购汇下单。 */
    @PostMapping("/deals")
    public ApiResult<BankFxDeal> deal(@Valid @RequestBody FxDealDTO dto) {
        return ApiResult.ok(service.deal(dto));
    }
}