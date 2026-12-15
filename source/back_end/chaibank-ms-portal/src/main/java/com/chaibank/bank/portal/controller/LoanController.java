package com.chaibank.portal.controller;

import com.chaibank.common.ApiResult;
import com.chaibank.loan.dto.LoanDTO;
import com.chaibank.loan.dto.RepaymentPlanDTO;
import com.chaibank.loan.entity.BankCredit;
import com.chaibank.loan.entity.BankLoan;
import com.chaibank.loan.service.LoanService;
import com.chaibank.loan.service.RepaymentPlanService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;

/** 授信与流动资金贷款。 */
@RestController
@RequestMapping("/api/bank")
@RequiredArgsConstructor
public class LoanController {

    private final LoanService loanService;
    private final RepaymentPlanService repaymentPlanService;

    /** 授信列表。 */
    @GetMapping("/credits")
    public ApiResult<List<BankCredit>> credits() {
        return ApiResult.ok(loanService.creditList());
    }

    /** 可提款授信。 */
    @GetMapping("/credits/usable")
    public ApiResult<List<BankCredit>> usable() {
        return ApiResult.ok(loanService.usableCredits());
    }

    /** 开立授信。 */
    @PostMapping("/credits")
    public ApiResult<BankCredit> openCredit(@RequestBody LoanDTO dto) {
        return ApiResult.ok(loanService.openCredit(dto));
    }

    /** 冻结 / 恢复 / 关闭授信。 */
    @PostMapping("/credits/{creditNo}/status")
    public ApiResult<BankCredit> changeStatus(@PathVariable String creditNo, @RequestParam String status) {
        return ApiResult.ok(loanService.changeCreditStatus(creditNo, status));
    }

    /** 借据列表。 */
    @GetMapping("/loans")
    public ApiResult<List<BankLoan>> loans() {
        return ApiResult.ok(loanService.loanList());
    }

    /** 提款放款。 */
    @PostMapping("/loans")
    public ApiResult<BankLoan> drawdown(@RequestBody LoanDTO dto) {
        return ApiResult.ok(loanService.drawdown(dto));
    }

    /** 还款计划，method 传空按借据上的还款方式。 */
    @GetMapping("/loans/{loanNo}/schedule")
    public ApiResult<RepaymentPlanDTO> schedule(@PathVariable String loanNo,
                                                @RequestParam(required = false) String method) {
        return ApiResult.ok(repaymentPlanService.plan(loanNo, method));
    }

    /** 还款计划试算，不落库。 */
    @GetMapping("/loans/schedule/simulate")
    public ApiResult<RepaymentPlanDTO> simulate(@RequestParam String method,
                                                @RequestParam long principalMinor,
                                                @RequestParam BigDecimal annualRate,
                                                @RequestParam int termMonths,
                                                @RequestParam(required = false) String drawdownDate) {
        LocalDate start = drawdownDate == null || drawdownDate.isBlank() ? LocalDate.now() : LocalDate.parse(drawdownDate);
        return ApiResult.ok(repaymentPlanService.simulate(method, principalMinor, annualRate, termMonths, start));
    }

    /** 还款结清。 */
    @PostMapping("/loans/{loanNo}/repay")
    public ApiResult<BankLoan> repay(@PathVariable String loanNo,
                             @RequestParam(required = false) Long interestMinor,
                             @RequestParam(required = false) String operator,
                             @RequestParam(required = false) String remark) {
        return ApiResult.ok(loanService.repay(loanNo, interestMinor, operator, remark));
    }

    /** 演示用：放款日与到期日前移 N 天。 */
    @PostMapping("/loans/{loanNo}/backdate")
    public ApiResult<BankLoan> backdate(@PathVariable String loanNo, @RequestParam int days) {
        return ApiResult.ok(loanService.backdate(loanNo, days));
    }

    /** 手工触发逾期扫描。 */
    @PostMapping("/loans/overdue")
    public ApiResult<Map<String, Object>> overdue() {
        return ApiResult.ok(loanService.markOverdue());
    }

    /** 概览。 */
    @GetMapping("/loans/summary")
    public ApiResult<Map<String, Object>> summary() {
        return ApiResult.ok(loanService.summary());
    }
}
