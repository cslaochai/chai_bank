package com.chaibank.portal.controller;

import com.baomidou.mybatisplus.core.metadata.IPage;
import com.chaibank.account.dto.BalancePoint;
import com.chaibank.account.dto.DepositDTO;
import com.chaibank.account.dto.TxnQuery;
import com.chaibank.account.entity.BankAccount;
import com.chaibank.account.entity.BankTxn;
import com.chaibank.account.service.AccountLimitService;
import com.chaibank.account.service.BankAccountService;
import com.chaibank.acquiring.dto.CardAuthDTO;
import com.chaibank.acquiring.entity.CardAuth;
import com.chaibank.acquiring.entity.ThreeDsSession;
import com.chaibank.acquiring.service.CardAuthService;
import com.chaibank.acquiring.service.ThreeDsService;
import com.chaibank.acquiring.vo.AuthVO;
import com.chaibank.common.ApiResult;
import com.chaibank.portal.service.TxnCsvService;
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
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.List;

/**
 * 银行机机接口：给收单/清算方（ChaiPay）直连调用。
 *
 * <p>本机联调不校验令牌；生产环境这类接口按「双向证书 + IP 白名单 + 报文签名」接入。
 */
@RestController
@RequestMapping("/api/bank")
@RequiredArgsConstructor
public class BankApiController {

    private final BankAccountService accounts;
    private final PayoutService payouts;
    private final StatementService statements;
    private final CardAuthService cardAuths;
    private final ThreeDsService threeDs;
    private final com.chaibank.org.service.BankOrgService orgs;
    private final com.chaibank.statement.service.ReconFileService reconFileService;
    private final com.chaibank.account.service.LedgerService ledger;
    private final TxnCsvService txnCsvs;
    private final AccountLimitService accountLimits;
    private final com.chaibank.account.service.AccountBalanceService accountBalances;
    private final com.chaibank.account.service.AccountReconService accountRecons;

    /** 分录列表。 */
    @GetMapping("/ledger/entries")
    public ApiResult<List<com.chaibank.account.entity.BankLedgerEntry>> ledgerEntries(
            @RequestParam(required = false) String accountNo,
            @RequestParam(defaultValue = "100") int limit) {
        return ApiResult.ok(ledger.entries(accountNo, limit));
    }

    /** 科目试算平衡表。 */
    @GetMapping("/ledger/trial-balance")
    public ApiResult<List<java.util.Map<String, Object>>> trialBalance() {
        return ApiResult.ok(ledger.trialBalance());
    }

    /** 借贷总额，校验平衡用。 */
    @GetMapping("/ledger/totals")
    public ApiResult<java.util.Map<String, Object>> ledgerTotals() {
        return ApiResult.ok(ledger.totals());
    }

    /** 立即补记一批流水（联调用，正常由定时任务补）。 */
    @PostMapping("/ledger/post")
    public ApiResult<Integer> ledgerPost(@RequestParam(defaultValue = "500") int limit) {
        return ApiResult.ok(ledger.postPending(limit));
    }

    /** 机构（法人）列表：收单方按 BIN 路由时需要知道有哪几家行。 */
    @GetMapping("/orgs")
    public ApiResult<List<com.chaibank.org.vo.OrgVO>> orgs() {
        return ApiResult.ok(orgs.list());
    }

    /** 账户列表。 */
    @GetMapping("/accounts")
    public ApiResult<List<BankAccount>> accounts(@RequestParam(required = false) String orgNo) {
        return ApiResult.ok(accounts.listAccounts(orgNo));
    }

    /** 单账户。 */
    @GetMapping("/accounts/{accountNo}")
    public ApiResult<BankAccount> account(@PathVariable String accountNo) {
        return ApiResult.ok(accounts.require(accountNo));
    }

    /** 账户流水。 */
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
        return ApiResult.ok(accounts.pageTxns(new TxnQuery(accountNo, from, to, direction, bizType,
                keyword, minAmountMinor, maxAmountMinor), page, size));
    }

    /** 当前筛选条件下的笔数与收支合计，账户页汇总条用。 */
    @GetMapping("/accounts/{accountNo}/txns/summary")
    public ApiResult<java.util.Map<String, Object>> txnSummary(
            @PathVariable String accountNo,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            @RequestParam(required = false) String direction,
            @RequestParam(required = false) String bizType,
            @RequestParam(required = false) String keyword,
            @RequestParam(required = false) Long minAmountMinor,
            @RequestParam(required = false) Long maxAmountMinor) {
        return ApiResult.ok(accounts.summaryTxns(new TxnQuery(accountNo, from, to, direction, bizType,
                keyword, minAmountMinor, maxAmountMinor)));
    }

    /** 账户限额维护：传空表示取消该维度限制。 */
    @PutMapping("/accounts/{accountNo}/limits")
    public ApiResult<BankAccount> updateLimits(@PathVariable String accountNo,
                                               @RequestParam(required = false) Long singleLimitMinor,
                                               @RequestParam(required = false) Long dailyLimitMinor) {
        return ApiResult.ok(accountLimits.updateLimits(accountNo, singleLimitMinor, dailyLimitMinor));
    }

    /** 今日剩余额度，未设日限额返回 null。 */
    @GetMapping("/accounts/{accountNo}/limits")
    public ApiResult<java.util.Map<String, Object>> limits(@PathVariable String accountNo) {
        BankAccount a = accountLimits.limitsOf(accountNo);
        if (a == null) {
            throw new com.chaibank.common.BizException("账户不存在：" + accountNo);
        }
        java.util.Map<String, Object> m = new java.util.LinkedHashMap<>();
        m.put("accountNo", a.getAccountNo());
        m.put("singleLimitMinor", a.getSingleLimitMinor());
        m.put("dailyLimitMinor", a.getDailyLimitMinor());
        m.put("todayDebitMinor", accountLimits.dailyDebitMinor(accountNo));
        m.put("dailyRemainingMinor", accountLimits.dailyRemaining(accountNo));
        return ApiResult.ok(m);
    }

    /** 余额构成：可用、部分冻结、全额冻结与止付，附在冻明细与今日额度。 */
    @GetMapping("/accounts/{accountNo}/balance-composition")
    public ApiResult<java.util.Map<String, Object>> balanceComposition(@PathVariable String accountNo) {
        return ApiResult.ok(accountBalances.composition(accountNo));
    }

    /** 账户对账：期初 + 期间净额 与 账面期末、流水余额链、分录覆盖三方对拍。 */
    @GetMapping("/accounts/{accountNo}/reconciliation")
    public ApiResult<java.util.Map<String, Object>> reconciliation(@PathVariable String accountNo,
                                                                  @RequestParam(required = false)
                                                                  @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
                                                                  @RequestParam(required = false)
                                                                  @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        LocalDate end = to == null ? LocalDate.now() : to;
        LocalDate start = from == null ? end.withDayOfMonth(1) : from;
        return ApiResult.ok(accountRecons.reconcile(accountNo, start, end));
    }

    /** 全行账户对账概览，只回不一致的账户。 */
    @GetMapping("/reconciliations/overview")
    public ApiResult<java.util.Map<String, Object>> reconOverview(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        LocalDate end = to == null ? LocalDate.now() : to;
        LocalDate start = from == null ? end.withDayOfMonth(1) : from;
        return ApiResult.ok(accountRecons.overview(start, end));
    }

    /** 近 N 日日终余额走势，账户页折线图用。 */
    @GetMapping("/accounts/{accountNo}/balance-trend")
    public ApiResult<List<BalancePoint>> balanceTrend(@PathVariable String accountNo,
                                                      @RequestParam(defaultValue = "7") int days) {
        return ApiResult.ok(accounts.balanceTrend(accountNo, days));
    }

    /** 按筛选条件导出明细 CSV。 */
    @GetMapping("/accounts/{accountNo}/txns.csv")
    public ResponseEntity<byte[]> txnCsv(@PathVariable String accountNo,
                                         @RequestParam(required = false)
                                         @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
                                         @RequestParam(required = false)
                                         @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
                                         @RequestParam(required = false) String direction,
                                         @RequestParam(required = false) String bizType,
                                         @RequestParam(required = false) String keyword,
                                         @RequestParam(required = false) Long minAmountMinor,
                                         @RequestParam(required = false) Long maxAmountMinor) {
        TxnQuery q = new TxnQuery(accountNo, from, to, direction, bizType, keyword, minAmountMinor, maxAmountMinor);
        return ResponseEntity.ok()
                .header("Content-Disposition", "attachment; filename=" + txnCsvs.fileName(q))
                .contentType(MediaType.parseMediaType("text/csv;charset=UTF-8"))
                .body(txnCsvs.build(q, TxnCsvService.MAX_ROWS));
    }

    // 分页查询统一走 TxnQuery：条件为空时等价于原来的纯日期分页，
    // 顺带把「账户不存在就报错」的校验带上，避免查空账号也返回 200。

    /** 入账（清算入账 / 柜面入金），按 refNo 幂等。 */
    @PostMapping("/deposits")
    public ApiResult<BankAccount> deposit(@Valid @RequestBody DepositDTO dto) {
        return ApiResult.ok(accounts.deposit(dto));
    }

    /** 收单清算入账：语义更明确的别名，清算批次直接打这里。 */
    @PostMapping("/settle/credit")
    public ApiResult<BankAccount> settleCredit(@Valid @RequestBody DepositDTO dto) {
        return ApiResult.ok(accounts.deposit(dto));
    }

    /** 受理出款。 */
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

    /** 出款单详情，收单方轮询用。 */
    @GetMapping("/payouts/{payoutNo}")
    public ApiResult<PayoutOrder> payout(@PathVariable String payoutNo) {
        return ApiResult.ok(payouts.require(payoutNo));
    }

    /** 发卡行授权。 */
    @PostMapping("/cards/authorize")
    public ApiResult<AuthVO> authorize(@Valid @RequestBody CardAuthDTO dto) {
        return ApiResult.ok(cardAuths.authorize(dto));
    }

    /** 3DS 挑战结果回填。 */
    @PostMapping("/cards/auth/{authNo}/challenge")
    public ApiResult<AuthVO> challenge(@PathVariable String authNo, @RequestParam boolean approve) {
        return ApiResult.ok(cardAuths.resolveChallenge(authNo, approve));
    }

    /** 预授权：先冻结额度，后续请款或撤销。 */
    @PostMapping("/cards/pre-auth")
    public ApiResult<AuthVO> preAuthorize(@Valid @RequestBody CardAuthDTO dto) {
        return ApiResult.ok(cardAuths.preAuthorize(dto));
    }

    /** 请款：从预授权扣实际金额，支持部分请款。 */
    @PostMapping("/cards/auth/{authNo}/capture")
    public ApiResult<AuthVO> capture(@PathVariable String authNo,
                                     @RequestBody(required = false) com.chaibank.acquiring.dto.CaptureDTO dto) {
        return ApiResult.ok(cardAuths.capture(authNo, dto == null ? null : dto.amountMinor()));
    }

    /** 撤销：释放预授权剩余额度，或冲正直接授权。 */
    @PostMapping("/cards/auth/{authNo}/void")
    public ApiResult<AuthVO> voidAuth(@PathVariable String authNo) {
        return ApiResult.ok(cardAuths.voidAuth(authNo));
    }

    /** 最近授权流水，排障与观察台用。 */
    @GetMapping("/cards/auths")
    public ApiResult<List<CardAuth>> auths(@RequestParam(defaultValue = "50") int limit) {
        return ApiResult.ok(cardAuths.recent(limit));
    }

    /** 授权报文：请求/响应原文与逐域解析。 */
    @GetMapping("/cards/auth/{authNo}/iso")
    public ApiResult<com.chaibank.acquiring.service.CardAuthService.IsoView> iso(@PathVariable String authNo) {
        return ApiResult.ok(cardAuths.isoOf(authNo));
    }

    /** 3DS2 认证（AReq）：低风险 frictionless，高风险转挑战。 */
    @PostMapping("/3ds/authenticate")
    public ApiResult<ThreeDsSession> threeDsStart(@RequestParam String authNo,
                                                 @RequestParam(required = false) String deviceChannel) {
        return ApiResult.ok(threeDs.start(authNo, deviceChannel));
    }

    /** 3DS2 挑战（CReq / CRes）。 */
    @PostMapping("/3ds/challenge")
    public ApiResult<ThreeDsSession> threeDsChallenge(@RequestParam String transId, @RequestParam String otp) {
        return ApiResult.ok(threeDs.challenge(transId, otp));
    }

    /** 查 3DS 会话。 */
    @GetMapping("/3ds/{transId}")
    public ApiResult<ThreeDsSession> threeDsGet(@PathVariable String transId) {
        return ApiResult.ok(threeDs.get(transId));
    }

    /** 3DS 认证记录，观察台展示用。 */
    @GetMapping("/3ds/sessions")
    public ApiResult<List<ThreeDsSession>> threeDsSessions(@RequestParam(defaultValue = "50") int limit) {
        return ApiResult.ok(threeDs.recent(limit));
    }

    /** 对账单列表。 */
    @GetMapping("/statements")
    public ApiResult<List<BankStatement>> statements(@RequestParam(required = false) String accountNo,
                                                     @RequestParam(defaultValue = "30") int limit) {
        return ApiResult.ok(statements.list(accountNo, limit));
    }

    /** 生成对账单（重跑覆盖）。 */
    @PostMapping("/statements/generate")
    public ApiResult<BankStatement> generate(@RequestParam String accountNo,
                                             @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date) {
        return ApiResult.ok(statements.generate(accountNo, date));
    }

    /** 对账文件列表。 */
    @GetMapping("/recon-files")
    public ApiResult<List<com.chaibank.statement.entity.BankReconFile>> reconFiles(
            @RequestParam(required = false) String orgNo,
            @RequestParam(defaultValue = "30") int limit) {
        return ApiResult.ok(reconFileService.list(orgNo, limit));
    }

    /** 生成（重跑覆盖）某法人某日对账文件。 */
    @PostMapping("/recon-files/generate")
    public ApiResult<com.chaibank.statement.entity.BankReconFile> generateReconFile(
            @RequestParam String orgNo,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date) {
        return ApiResult.ok(reconFileService.generate(orgNo, date));
    }

    /** 下载对账文件正文（HDR/DTL/TRL 三段）。 */
    @GetMapping("/recon-files/{fileNo}/download")
    public ResponseEntity<byte[]> reconFile(@PathVariable String fileNo) {
        com.chaibank.statement.entity.BankReconFile file = reconFileService.require(fileNo);
        byte[] body = reconFileService.content(fileNo).getBytes(StandardCharsets.UTF_8);
        return ResponseEntity.ok()
                .header("Content-Disposition", "attachment; filename=" + file.getFileName())
                .contentType(MediaType.parseMediaType("text/plain; charset=UTF-8"))
                .body(body);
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
}