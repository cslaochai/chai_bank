package com.chaibank.transfer.clearing.controller;

import com.chaibank.common.ApiResult;
import com.chaibank.transfer.clearing.dto.ClearingMessageDTO;
import com.chaibank.transfer.clearing.entity.BankClearingMessage;
import com.chaibank.transfer.clearing.entity.BankClearingQueue;
import com.chaibank.transfer.clearing.entity.BankParticipant;
import com.chaibank.transfer.clearing.entity.BankSettlementSession;
import com.chaibank.transfer.clearing.entity.BankSigningKey;
import com.chaibank.transfer.clearing.service.ClearingMessageService;
import com.chaibank.transfer.clearing.service.ClearingSignatureService;
import com.chaibank.transfer.clearing.service.AmlRuleService;
import com.chaibank.transfer.clearing.service.SettlementSessionService;
import com.chaibank.transfer.clearing.vo.ClearingSendVO;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/** 跨境清算报文接口：成员机构、pacs.008 发起、pacs.002 回执、camt.056 退汇。 */
@RestController
@RequestMapping("/api/bank/clearing")
@RequiredArgsConstructor
public class ClearingController {

    private final ClearingMessageService clearing;
    private final SettlementSessionService sessions;
    private final ClearingSignatureService signer;
    private final AmlRuleService aml;

    /** 清算成员机构。 */
    @GetMapping("/participants")
    public ApiResult<List<BankParticipant>> participants() {
        return ApiResult.ok(clearing.participants());
    }

    /** 调整成员的日间透支额度。 */
    @PostMapping("/participants/{participantNo}/overdraft")
    public ApiResult<BankParticipant> overdraft(@PathVariable String participantNo,
                                                @RequestParam long limitMinor) {
        return ApiResult.ok(clearing.updateOverdraft(participantNo, limitMinor));
    }

    /** 今日清算场次。 */
    @GetMapping("/sessions")
    public ApiResult<List<BankSettlementSession>> sessions() {
        return ApiResult.ok(sessions.today());
    }

    /** 关场：统计笔数与金额后关闭场次。 */
    @PostMapping("/sessions/{sessionNo}/close")
    public ApiResult<BankSettlementSession> closeSession(@PathVariable String sessionNo,
                                                         @RequestParam(required = false) String operator) {
        return ApiResult.ok(sessions.close(sessionNo, operator));
    }

    /** 报文签名公钥（X.509 Base64）与指纹。 */
    @GetMapping("/signing-key")
    public ApiResult<java.util.Map<String, Object>> signingKey() {
        return ApiResult.ok(java.util.Map.of(
                "algorithm", "SHA256withECDSA",
                "curve", "secp256r1",
                "keyVersion", signer.active().getKeyVersion(),
                "publicKey", signer.publicKeyBase64(),
                "fingerprint", signer.fingerprint()));
    }

    /** 全部签名密钥（含已停用）。 */
    @GetMapping("/signing-keys")
    public ApiResult<java.util.List<BankSigningKey>> signingKeys() {
        return ApiResult.ok(signer.list());
    }

    /** 轮换签名密钥：新对启用，旧对停用但保留公钥。 */
    @PostMapping("/signing-keys/rotate")
    public ApiResult<BankSigningKey> rotate(@RequestParam(required = false) String operator) {
        return ApiResult.ok(signer.rotate(operator));
    }

    /** 手动跑一次反洗钱拆分规则（平时每小时自动跑）。 */
    @PostMapping("/aml/scan")
    public ApiResult<java.util.Map<String, Object>> amlScan(@RequestParam(required = false) String bizDate) {
        java.time.LocalDate day = bizDate == null || bizDate.isBlank() ? null : java.time.LocalDate.parse(bizDate);
        int n = aml.scan(day);
        return ApiResult.ok(java.util.Map.of("created", n));
    }

    /** 用对应版本的公钥复验报文签名。 */
    @PostMapping("/messages/{msgId}/verify")
    public ApiResult<java.util.Map<String, Object>> verify(@PathVariable String msgId) {
        BankClearingMessage msg = clearing.require(msgId);
        boolean ok = signer.verify(msg.getPayload(), msg.getSignature(), msg.getSignKeyVersion());
        java.util.Map<String, Object> r = new java.util.LinkedHashMap<>();
        r.put("msgId", msgId);
        r.put("valid", ok);
        r.put("keyVersion", msg.getSignKeyVersion());
        r.put("mac", msg.getMac() == null ? "" : msg.getMac());
        return ApiResult.ok(r);
    }

    /** 最近报文。 */
    @GetMapping("/messages")
    public ApiResult<List<BankClearingMessage>> messages(@RequestParam(defaultValue = "50") int limit) {
        return ApiResult.ok(clearing.latest(limit));
    }

    /**
     * 多币种集中清算汇总。
     *
     * @param bizDate 清算日 yyyy-MM-dd，空取当天
     * @return 按币种的笔数与金额（分）
     */
    @GetMapping("/report/currencies")
    public ApiResult<java.util.List<java.util.Map<String, Object>>> currencyReport(
            @RequestParam(required = false) @org.springframework.format.annotation.DateTimeFormat(iso = org.springframework.format.annotation.DateTimeFormat.ISO.DATE) java.time.LocalDate bizDate) {
        return ApiResult.ok(clearing.currencyReport(bizDate));
    }

    /** 报文详情。 */
    @GetMapping("/messages/{msgId}")
    public ApiResult<BankClearingMessage> detail(@PathVariable String msgId) {
        return ApiResult.ok(clearing.require(msgId));
    }

    /** 该报文派生的回执与退汇。 */
    @GetMapping("/messages/{msgId}/related")
    public ApiResult<List<BankClearingMessage>> related(@PathVariable String msgId) {
        return ApiResult.ok(clearing.related(msgId));
    }

    /** 发起一笔客户汇款。 */
    @PostMapping("/messages")
    public ApiResult<ClearingSendVO> submit(@RequestBody ClearingMessageDTO dto) {
        return ApiResult.ok(clearing.submit(dto));
    }

    /** 对已清算报文发起退汇。 */
    @PostMapping("/messages/{msgId}/return")
    public ApiResult<BankClearingMessage> requestReturn(@PathVariable String msgId,
                                                        @RequestParam(required = false) String reasonCode) {
        return ApiResult.ok(clearing.requestReturn(msgId, reasonCode));
    }

    /** 排队中的报文与历史。 */
    @GetMapping("/queue")
    public ApiResult<List<BankClearingQueue>> queue(@RequestParam(defaultValue = "50") int limit) {
        return ApiResult.ok(clearing.queueList(limit));
    }

    /** 手动触发一次排队释放，调度每 5 秒也会自动跑。 */
    @PostMapping("/queue/release")
    public ApiResult<Integer> releaseQueue() {
        return ApiResult.ok(clearing.releaseQueued());
    }
}
