package com.chaibank.portal.controller;

import com.baomidou.mybatisplus.core.metadata.IPage;
import com.chaibank.account.dto.BalancePoint;
import com.chaibank.account.dto.TxnQuery;
import com.chaibank.account.entity.BankAccount;
import com.chaibank.account.entity.BankTxn;
import com.chaibank.account.service.BankAccountService;
import com.chaibank.acquiring.entity.CardAuth;
import com.chaibank.acquiring.service.CardAuthService;
import com.chaibank.acquiring.service.ThreeDsService;
import com.chaibank.common.ApiResult;
import com.chaibank.portal.dto.LoginDTO;
import com.chaibank.portal.service.PortalService;
import com.chaibank.portal.vo.LoginVO;
import com.chaibank.portal.vo.OverviewVO;
import com.chaibank.security.CurrentUser;
import com.chaibank.statement.entity.BankStatement;
import com.chaibank.statement.service.StatementService;
import com.chaibank.transfer.dto.PayoutDTO;
import com.chaibank.transfer.entity.PayoutOrder;
import com.chaibank.transfer.service.PayoutService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;

/** 企业网银门户接口：登录后凭令牌访问。 */
@RestController
@RequestMapping("/api/portal")
@RequiredArgsConstructor
public class PortalController {

    private final PortalService portal;
    private final com.chaibank.portal.service.PortalStatsService statsService;
    private final BankAccountService accounts;
    private final PayoutService payouts;
    private final StatementService statements;
    private final CardAuthService cardAuths;
    private final ThreeDsService threeDs;
    private final com.chaibank.org.service.BankOrgService orgs;
    private final com.chaibank.statement.service.ReconFileService reconFiles;
    private final com.chaibank.account.service.LedgerService ledger;
    private final com.chaibank.account.service.AccountLimitService limits;
    private final com.chaibank.account.service.AccountBalanceService balances;

    /** 余额构成：可用、冻结、止付与今日额度。 */
    @GetMapping("/accounts/{accountNo}/balance-composition")
    public ApiResult<Map<String, Object>> balanceComposition(@PathVariable String accountNo) {
        return ApiResult.ok(balances.composition(accountNo));
    }

    /** 账户限额与今日剩余额度。 */
    @GetMapping("/accounts/{accountNo}/limits")
    public ApiResult<Map<String, Object>> limits(@PathVariable String accountNo) {
        BankAccount a = limits.limitsOf(accountNo);
        if (a == null) {
            throw new com.chaibank.common.BizException("账户不存在：" + accountNo);
        }
        Map<String, Object> m = new java.util.LinkedHashMap<>();
        m.put("accountNo", a.getAccountNo());
        m.put("singleLimitMinor", a.getSingleLimitMinor());
        m.put("dailyLimitMinor", a.getDailyLimitMinor());
        m.put("todayDebitMinor", limits.dailyDebitMinor(accountNo));
        m.put("dailyRemainingMinor", limits.dailyRemaining(accountNo));
        return ApiResult.ok(m);
    }

    /** 维护限额，传空即取消该维度限制。 */
    @org.springframework.web.bind.annotation.PutMapping("/accounts/{accountNo}/limits")
    public ApiResult<BankAccount> updateLimits(@PathVariable String accountNo,
                                               @RequestParam(required = false) Long singleLimitMinor,
                                               @RequestParam(required = false) Long dailyLimitMinor) {
        return ApiResult.ok(limits.updateLimits(accountNo, singleLimitMinor, dailyLimitMinor));
    }

    /** 分录列表。 */
    @GetMapping("/ledger/entries")
    public ApiResult<List<com.chaibank.account.entity.BankLedgerEntry>> ledgerEntries(
            @RequestParam(required = false) String accountNo,
            @RequestParam(defaultValue = "100") int limit) {
        return ApiResult.ok(ledger.entries(accountNo, limit));
    }

    /** 试算平衡表。 */
    @GetMapping("/ledger/trial-balance")
    public ApiResult<List<java.util.Map<String, Object>>> trialBalance() {
        return ApiResult.ok(ledger.trialBalance());
    }

    /** 借贷总额。 */
    @GetMapping("/ledger/totals")
    public ApiResult<java.util.Map<String, Object>> ledgerTotals() {
        return ApiResult.ok(ledger.totals());
    }

    /** 立即补记。 */
    @PostMapping("/ledger/post")
    public ApiResult<Integer> ledgerPost(@RequestParam(defaultValue = "500") int limit) {
        return ApiResult.ok(ledger.postPending(limit));
    }

    /**
     * 差错冲正：按原流水生成反向红字流水，记账域随后补红字分录。
     *
     * @param txnNo  原流水号
     * @param reason 冲正原因
     * @return 冲正流水
     */
    @PostMapping("/txns/{txnNo}/reverse")
    public ApiResult<com.chaibank.account.entity.BankTxn> reverseTxn(
            @PathVariable String txnNo,
            @RequestParam(required = false) String reason) {
        return ApiResult.ok(accounts.reverse(txnNo, reason));
    }

    /** 日终对账文件列表。 */
    @GetMapping("/recon-files")
    public ApiResult<List<com.chaibank.statement.entity.BankReconFile>> reconFiles(
            @RequestParam(required = false) String orgNo,
            @RequestParam(defaultValue = "30") int limit) {
        return ApiResult.ok(reconFiles.list(orgNo, limit));
    }

    /** 生成 / 重跑某法人某日对账文件。 */
    @PostMapping("/recon-files/generate")
    public ApiResult<com.chaibank.statement.entity.BankReconFile> generateReconFile(
            @RequestParam String orgNo,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date) {
        return ApiResult.ok(reconFiles.generate(orgNo, date));
    }

    /** 对账文件正文，网银页面直接预览。 */
    @GetMapping("/recon-files/{fileNo}/content")
    public ApiResult<String> reconFileContent(@PathVariable String fileNo) {
        return ApiResult.ok(reconFiles.content(fileNo));
    }

    /** 机构（法人）列表：境内 / 境外两家。 */
    @GetMapping("/orgs")
    public ApiResult<List<com.chaibank.org.vo.OrgVO>> orgs() {
        return ApiResult.ok(orgs.list());
    }

    /** 登录。 */
    @PostMapping("/login")
    public ApiResult<LoginVO> login(@Valid @RequestBody LoginDTO dto) {
        return ApiResult.ok(portal.login(dto));
    }

    /** 当前用户。 */
    @GetMapping("/me")
    public ApiResult<LoginVO.UserVO> me() {
        return ApiResult.ok(portal.me(CurrentUser.username()));
    }

    /** 首页总览。 */
    @GetMapping("/overview")
    public ApiResult<OverviewVO> overview() {
        return ApiResult.ok(portal.overview());
    }

    /** 运营看板：清算、卡、工单、营业日的当日汇总。 */
    @GetMapping("/stats")
    public ApiResult<com.chaibank.portal.vo.PortalStatsVO> stats() {
        return ApiResult.ok(statsService.stats());
    }

    /** 看板走势：近 N 日授权、清算、出入账，末位是今天。 */
    @GetMapping("/stats/trend")
    public ApiResult<com.chaibank.portal.vo.TrendVO> trend(@RequestParam(defaultValue = "7") int days) {
        return ApiResult.ok(statsService.trend(days));
    }

    /** 账户列表，可按法人过滤。 */
    @GetMapping("/accounts")
    public ApiResult<List<BankAccount>> accounts(@RequestParam(required = false) String orgNo) {
        return ApiResult.ok(accounts.listAccounts(orgNo));
    }

    /** 账户流水，支持方向、业务类型、关键字、金额区间筛选。 */
    @GetMapping("/accounts/{accountNo}/txns")
    public ApiResult<IPage<BankTxn>> txns(@PathVariable String accountNo,
                                          @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
                                          @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
                                          @RequestParam(required = false) String direction,
                                          @RequestParam(required = false) String bizType,
                                          @RequestParam(required = false) String keyword,
                                          @RequestParam(required = false) Long minAmountMinor,
                                          @RequestParam(required = false) Long maxAmountMinor,
                                          @RequestParam(defaultValue = "1") int page,
                                          @RequestParam(defaultValue = "20") int size) {
        return ApiResult.ok(accounts.pageTxns(
                new TxnQuery(accountNo, from, to, direction, bizType, keyword, minAmountMinor, maxAmountMinor),
                page, size));
    }

    /** 筛选结果合计，账户页汇总条用。 */
    @GetMapping("/accounts/{accountNo}/txns/summary")
    public ApiResult<Map<String, Object>> txnSummary(
            @PathVariable String accountNo,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            @RequestParam(required = false) String direction,
            @RequestParam(required = false) String bizType,
            @RequestParam(required = false) String keyword,
            @RequestParam(required = false) Long minAmountMinor,
            @RequestParam(required = false) Long maxAmountMinor) {
        return ApiResult.ok(accounts.summaryTxns(
                new TxnQuery(accountNo, from, to, direction, bizType, keyword, minAmountMinor, maxAmountMinor)));
    }

    /** 近 N 日日终余额走势。 */
    @GetMapping("/accounts/{accountNo}/balance-trend")
    public ApiResult<List<BalancePoint>> balanceTrend(@PathVariable String accountNo,
                                                      @RequestParam(defaultValue = "7") int days) {
        return ApiResult.ok(accounts.balanceTrend(accountNo, days));
    }

    /** 网银发起出款。 */
    @PostMapping("/payouts")
    public ApiResult<PayoutOrder> submitPayout(@Valid @RequestBody PayoutDTO dto) {
        return ApiResult.ok(payouts.submit(dto));
    }

    /** 出款列表。 */
    @GetMapping("/payouts")
    public ApiResult<IPage<PayoutOrder>> payouts(@RequestParam(required = false) String status,
                                                 @RequestParam(required = false) String accountNo,
                                                 @RequestParam(defaultValue = "1") int page,
                                                 @RequestParam(defaultValue = "20") int size) {
        return ApiResult.ok(payouts.page(status, accountNo, page, size));
    }

    /** 对账单列表。 */
    @GetMapping("/statements")
    public ApiResult<List<BankStatement>> statements(@RequestParam(required = false) String accountNo,
                                                     @RequestParam(defaultValue = "30") int limit) {
        return ApiResult.ok(statements.list(accountNo, limit));
    }

    /** 生成对账单。 */
    @PostMapping("/statements/generate")
    public ApiResult<BankStatement> generate(@RequestParam String accountNo,
                                             @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date) {
        return ApiResult.ok(statements.generate(accountNo, date));
    }

    /** 下载对账单 CSV。 */
    @GetMapping("/statements/{statementNo}/csv")
    public ResponseEntity<byte[]> statementCsv(@PathVariable String statementNo) {
        byte[] body = ("\ufeff" + statements.csv(statementNo)).getBytes(StandardCharsets.UTF_8);
        return ResponseEntity.ok()
                .header("Content-Disposition", "attachment; filename=" + statementNo + ".csv")
                .contentType(MediaType.parseMediaType("text/csv; charset=UTF-8"))
                .body(body);
    }

    /** 授权流水（观察台轮询）。 */
    @GetMapping("/cards/auths")
    public ApiResult<List<CardAuth>> auths(@RequestParam(defaultValue = "50") int limit) {
        return ApiResult.ok(cardAuths.recent(limit));
    }

    /** 发起预授权（网银侧联调用）。 */
    @PostMapping("/cards/pre-auth")
    public ApiResult<com.chaibank.acquiring.vo.AuthVO> preAuthorize(
            @Valid @RequestBody com.chaibank.acquiring.dto.CardAuthDTO dto) {
        return ApiResult.ok(cardAuths.preAuthorize(dto));
    }

    /** 3DS 挑战结果回填。 */
    @PostMapping("/cards/auth/{authNo}/challenge")
    public ApiResult<com.chaibank.acquiring.vo.AuthVO> challenge(@PathVariable String authNo,
                                                                 @RequestParam boolean approve) {
        return ApiResult.ok(cardAuths.resolveChallenge(authNo, approve));
    }

    /** 请款。 */
    @PostMapping("/cards/auth/{authNo}/capture")
    public ApiResult<com.chaibank.acquiring.vo.AuthVO> capture(
            @PathVariable String authNo,
            @RequestBody(required = false) com.chaibank.acquiring.dto.CaptureDTO dto) {
        return ApiResult.ok(cardAuths.capture(authNo, dto == null ? null : dto.amountMinor()));
    }

    /** 撤销。 */
    @PostMapping("/cards/auth/{authNo}/void")
    public ApiResult<com.chaibank.acquiring.vo.AuthVO> voidAuth(@PathVariable String authNo) {
        return ApiResult.ok(cardAuths.voidAuth(authNo));
    }

    /** 授权报文详情。 */
    @GetMapping("/cards/auth/{authNo}/iso")
    public ApiResult<com.chaibank.acquiring.service.CardAuthService.IsoView> iso(@PathVariable String authNo) {
        return ApiResult.ok(cardAuths.isoOf(authNo));
    }

    /** 3DS2 认证发起。 */
    @PostMapping("/3ds/authenticate")
    public ApiResult<com.chaibank.acquiring.entity.ThreeDsSession> threeDsStart(
            @RequestParam String authNo,
            @RequestParam(required = false) String deviceChannel) {
        return ApiResult.ok(threeDs.start(authNo, deviceChannel));
    }

    /** 3DS2 挑战提交。 */
    @PostMapping("/3ds/challenge")
    public ApiResult<com.chaibank.acquiring.entity.ThreeDsSession> threeDsChallenge(
            @RequestParam String transId, @RequestParam String otp) {
        return ApiResult.ok(threeDs.challenge(transId, otp));
    }

    /** 3DS 认证记录。 */
    @GetMapping("/3ds/sessions")
    public ApiResult<List<com.chaibank.acquiring.entity.ThreeDsSession>> threeDsSessions(
            @RequestParam(defaultValue = "50") int limit) {
        return ApiResult.ok(threeDs.recent(limit));
    }
}