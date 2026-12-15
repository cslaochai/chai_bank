package com.chaibank.ops.businessdate.controller;

import com.chaibank.common.ApiResult;
import com.chaibank.ops.businessdate.entity.BankBusinessDate;
import com.chaibank.ops.businessdate.service.BusinessDateService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/** 营业日接口：查当前营业日、查历史、日切。 */
@RestController
@RequestMapping("/api/bank/business-date")
@RequiredArgsConstructor
public class BusinessDateController {

    private final BusinessDateService dates;

    /** 当前营业日。 */
    @GetMapping
    public ApiResult<BankBusinessDate> current() {
        return ApiResult.ok(dates.current());
    }

    /** 最近营业日。 */
    @GetMapping("/history")
    public ApiResult<List<BankBusinessDate>> history(@RequestParam(defaultValue = "14") int limit) {
        return ApiResult.ok(dates.recent(limit));
    }

    /** 日切：封存当前营业日并开次日。 */
    @PostMapping("/cut")
    public ApiResult<BankBusinessDate> cut(@RequestParam(required = false) String operator) {
        return ApiResult.ok(dates.cut(operator));
    }
}