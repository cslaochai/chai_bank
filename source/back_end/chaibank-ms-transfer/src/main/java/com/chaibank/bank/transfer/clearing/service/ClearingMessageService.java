package com.chaibank.transfer.clearing.service;

import com.chaibank.common.BizException;
import com.chaibank.common.Enums;
import com.chaibank.common.IdGen;
import com.chaibank.transfer.clearing.dto.ClearingMessageDTO;
import com.chaibank.transfer.clearing.entity.BankClearingMessage;
import com.chaibank.transfer.clearing.entity.BankClearingQueue;
import com.chaibank.transfer.clearing.entity.BankParticipant;
import com.chaibank.transfer.clearing.repository.BankClearingMessageRepository;
import com.chaibank.transfer.clearing.repository.BankClearingQueueRepository;
import com.chaibank.transfer.clearing.repository.BankParticipantRepository;
import com.chaibank.transfer.clearing.service.ClearingSettlementService.DebitOutcome;
import com.chaibank.transfer.clearing.vo.ClearingSendVO;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.HexFormat;
import java.util.List;

/**
 * 跨境清算报文域：按 ISO 20022 组 pacs.008 客户汇款，清算机构回 pacs.002 状态，退汇走 camt.056。
 *
 * <p>卡基清算（ISO 8583）解决的是卡交易授权与卡组织清算，跨境大额/小额汇款走的是报文清算，
 * 两者在行内是两套入口，这里补齐后者：报文全文落库、按 HMAC 做鉴别码、状态机只有
 * PDNG → ACSC / RJCT 三条边。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ClearingMessageService {

    /** 报文类型。 */
    private static final String PAC_008 = Enums.MessageType.PACS_008.code();
    private static final String PAC_002 = Enums.MessageType.PACS_002.code();
    private static final String CAMT_056 = Enums.MessageType.CAMT_056.code();
    private static final String CAMT_029 = Enums.MessageType.CAMT_029.code();

    /** 报文状态。 */
    private static final String ACSC = Enums.ClearingStatus.ACSC.name();
    private static final String RJCT = Enums.ClearingStatus.RJCT.name();
    private static final String PDNG = Enums.ClearingStatus.PDNG.name();

    private static final DateTimeFormatter CRE_DT = DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss");

    private final BankParticipantRepository participants;
    private final BankClearingMessageRepository messages;
    private final BankClearingQueueRepository queue;
    private final ClearingSettlementService settlement;
    private final SettlementSessionService sessions;
    private final ClearingSignatureService signer;
    private final com.chaibank.ops.ticket.service.TicketService tickets;
    private final com.chaibank.ops.compliance.service.ComplianceService compliance;

    /** 报文鉴别码密钥，演示明文，生产放 HSM。 */
    @Value("${chaibank.clearing.mac-key:0123456789ABCDEF0123456789ABCDEF}")
    private String macKey;

    /** 清算系统标识：境内 CIPS、境外 SWIFT。 */
    @Value("${chaibank.clearing.system:CIPS}")
    private String clearingSystem;

    /** 排队最长挂起时长（分钟），超时自动撤销，避免报文永久滞留。 */
    @Value("${chaibank.clearing.queue-expire-minutes:120}")
    private long queueExpireMinutes;

    /** 退汇时限（小时）：报文清算后超过窗口不再受理退汇。 */
    @Value("${chaibank.clearing.return-window-hours:72}")
    private long returnWindowHours;

    /** 成员机构清单。 */
    public List<BankParticipant> participants() {
        return participants.listAll();
    }

    /** 最近报文。 */
    public List<BankClearingMessage> latest(int limit) {
        return messages.latest(Math.min(Math.max(limit, 1), 200));
    }

    /**
     * 多币种集中清算汇总：按币种把当日报文拆成已清算 / 处理中 / 拒绝三档。
     *
     * <p>一个法人可能同时跑人民币和美元两条腿，报表按币种分开算，不做折算——折算要汇率，
     * 汇率口径各省一套，那是财务的事。净头寸只对 ACSC 报文求和，代表当日真正要结的钱。
     *
     * @param bizDate 清算日，空取当天
     * @return 按币种汇总的行
     */
    public List<java.util.Map<String, Object>> currencyReport(java.time.LocalDate bizDate) {
        java.time.LocalDate day = bizDate == null ? java.time.LocalDate.now() : bizDate;
        List<BankClearingMessage> rows = messages.listByBizDate(day);
        java.util.Map<String, java.util.Map<String, Object>> buckets = new java.util.LinkedHashMap<>();
        for (BankClearingMessage m : rows) {
            if (!PAC_008.equals(m.getMsgType())) {
                continue;
            }
            String cur = m.getCurrency() == null ? "CNY" : m.getCurrency();
            java.util.Map<String, Object> b = buckets.computeIfAbsent(cur, k -> {
                java.util.Map<String, Object> x = new java.util.LinkedHashMap<>();
                x.put("currency", k);
                x.put("total", 0);
                x.put("totalMinor", 0L);
                x.put("cleared", 0);
                x.put("clearedMinor", 0L);
                x.put("pending", 0);
                x.put("pendingMinor", 0L);
                x.put("rejected", 0);
                x.put("rejectedMinor", 0L);
                return x;
            });
            String st = m.getStatus();
            long amt = m.getAmountMinor() == null ? 0L : m.getAmountMinor();
            b.put("total", (int) b.get("total") + 1);
            b.put("totalMinor", (long) b.get("totalMinor") + amt);
            if (ACSC.equals(st)) {
                b.put("cleared", (int) b.get("cleared") + 1);
                b.put("clearedMinor", (long) b.get("clearedMinor") + amt);
            } else if (RJCT.equals(st)) {
                b.put("rejected", (int) b.get("rejected") + 1);
                b.put("rejectedMinor", (long) b.get("rejectedMinor") + amt);
            } else {
                b.put("pending", (int) b.get("pending") + 1);
                b.put("pendingMinor", (long) b.get("pendingMinor") + amt);
            }
        }
        return new java.util.ArrayList<>(buckets.values());
    }

    /** 报文详情（含全文）。 */
    public BankClearingMessage require(String msgId) {
        return messages.findByMsgId(msgId).orElseThrow(() -> new BizException("报文不存在：" + msgId));
    }

    /** 某报文派生的回执与退汇报文。 */
    public List<BankClearingMessage> related(String msgId) {
        return messages.listByRef(msgId);
    }

    /**
     * 维护成员的日间透支额度。
     *
     * @param participantNo 成员号
     * @param limitMinor    额度（分）
     * @return 更新后的成员
     */
    @Transactional
    public BankParticipant updateOverdraft(String participantNo, long limitMinor) {
        if (limitMinor < 0) {
            throw new BizException("透支额度不能为负：" + limitMinor);
        }
        BankParticipant p = participants.findByNo(participantNo)
                .orElseThrow(() -> new BizException("清算成员不存在：" + participantNo));
        p.setOverdraftLimitMinor(limitMinor);
        p.setUpdatedAt(LocalDateTime.now());
        participants.updateById(p);
        log.info("成员 {} 透支额度调整为 {} 分", participantNo, limitMinor);
        return p;
    }

    /** 排队中的报文与历史记录。 */
    public List<BankClearingQueue> queueList(int limit) {
        return queue.listRecent(limit);
    }

    /** 入队：额度不够时挂起，等有资金进来再放行。 */
    private void enqueue(BankClearingMessage msg, String senderNo, String receiverNo) {
        BankClearingQueue q = new BankClearingQueue();
        q.setMsgId(msg.getMsgId());
        q.setSenderNo(senderNo);
        q.setReceiverNo(receiverNo);
        q.setAmountMinor(msg.getAmountMinor());
        q.setCurrency(msg.getCurrency());
        q.setStatus("QUEUED");
        q.setReason("余额与日间透支额度均不足");
        q.setCreatedAt(LocalDateTime.now());
        queue.save(q);
        log.info("报文排队 {} 金额 {}", msg.getMsgId(), msg.getAmountMinor());
    }

    /**
     * 释放排队报文：逐笔重试扣账，扣得动就入账并补一条 ACSC 回执。
     *
     * @return 本次放行的笔数
     */
    @Transactional
    public int releaseQueued() {
        List<BankClearingQueue> pending = queue.listQueued(50);
        int released = 0;
        for (BankClearingQueue q : pending) {
            BankClearingMessage msg = messages.findByMsgId(q.getMsgId()).orElse(null);
            BankParticipant sender = participants.findByNo(q.getSenderNo()).orElse(null);
            BankParticipant receiver = participants.findByNo(q.getReceiverNo()).orElse(null);
            if (msg == null || sender == null || receiver == null) {
                q.setStatus("DROPPED");
                q.setReleasedAt(LocalDateTime.now());
                queue.updateById(q);
                continue;
            }
            DebitOutcome outcome = settlement.debitPayer(sender, q.getAmountMinor(), q.getCurrency(),
                    q.getMsgId(), msg.getCreditorName(), msg.getCreditorAccount());
            if (outcome == DebitOutcome.INSUFFICIENT) {
                // 挂满超时时间仍放不出，按排队超时撤销，回 RJCT 避免报文永久挂着
                if (q.getCreatedAt() != null
                        && q.getCreatedAt().plusMinutes(queueExpireMinutes).isBefore(LocalDateTime.now())) {
                    msg.setStatus(RJCT);
                    msg.setRejectCode("AM04");
                    msg.setRejectReason("排队超时撤销");
                    msg.setUpdatedAt(LocalDateTime.now());
                    messages.updateById(msg);
                    messages.save(buildAck(msg, RJCT, "AM04", "排队超时撤销"));
                    q.setStatus("EXPIRED");
                    q.setReason("排队超时撤销");
                    q.setReleasedAt(LocalDateTime.now());
                    queue.updateById(q);
                    tickets.auto("CLEARING", msg.getMsgId(), "清算排队超时撤销",
                            "报文挂满 " + queueExpireMinutes + " 分钟仍无法扣账，已按 AM04 撤销",
                            msg.getAmountMinor(), msg.getCurrency(), "CHB-CN", "P2");
                    log.info("排队报文超时撤销 {}", q.getMsgId());
                }
                continue;
            }
            settlement.creditPayee(receiver, q.getAmountMinor(), q.getCurrency(), q.getMsgId(),
                    msg.getDebtorName(), msg.getDebtorAccount());
            msg.setStatus(ACSC);
            msg.setRejectReason(outcome == DebitOutcome.OVERDRAFT ? "日间透支" : null);
            msg.setUpdatedAt(LocalDateTime.now());
            messages.updateById(msg);
            messages.save(buildAck(msg, ACSC, null, null));
            q.setStatus("RELEASED");
            q.setReleasedAt(LocalDateTime.now());
            queue.updateById(q);
            released++;
            largeReport(q.getMsgId(), msg.getDebtorAccount(), msg.getCreditorName(),
                    q.getAmountMinor(), q.getCurrency());
            log.info("排队报文放行 {} 金额 {}", q.getMsgId(), q.getAmountMinor());
        }
        return released;
    }

    /**
     * 发起一笔客户汇款：组 pacs.008，校验成员与币种，落报文并模拟清算机构回执。
     *
     * @param dto 汇款要素
     * @return 报文、回执与全文
     */
    @Transactional
    public ClearingSendVO submit(ClearingMessageDTO dto) {
        long start = System.currentTimeMillis();
        BankParticipant sender = requireParticipant(dto.senderNo(), "付款行");
        BankParticipant receiver = requireParticipant(dto.receiverNo(), "收款行");
        if (sender.getParticipantNo().equals(receiver.getParticipantNo())) {
            throw new BizException("付款行与收款行不能是同一家成员机构");
        }
        if (dto.amountMinor() == null || dto.amountMinor() <= 0) {
            throw new BizException("汇款金额必须大于 0");
        }
        String currency = dto.currency() == null || dto.currency().isBlank()
                ? sender.getCurrency() : dto.currency().toUpperCase();
        if (!currency.equals(sender.getCurrency())) {
            throw new BizException("付款行 " + sender.getParticipantNo() + " 的清算币种为 "
                    + sender.getCurrency() + "，不接受 " + currency);
        }
        LocalDate valueDate = dto.valueDate() == null ? LocalDate.now() : dto.valueDate();
        String remark = dto.remark() == null ? "" : dto.remark();

        String msgId = IdGen.next("PAC");
        String bizMsgId = IdGen.next("E2E");
        String xml = pacs008Xml(msgId, bizMsgId, sender, receiver, dto, currency, valueDate, remark);
        String mac = mac(xml);

        BankClearingMessage msg = new BankClearingMessage();
        msg.setMsgId(msgId);
        msg.setBizMsgId(bizMsgId);
        msg.setMsgType(PAC_008);
        msg.setSessionNo(sessions.currentSessionNo());
        msg.setSenderNo(sender.getParticipantNo());
        msg.setSenderBic(sender.getBic());
        msg.setReceiverNo(receiver.getParticipantNo());
        msg.setReceiverBic(receiver.getBic());
        msg.setAmountMinor(dto.amountMinor());
        msg.setCurrency(currency);
        msg.setDebtorName(dto.debtorName());
        msg.setDebtorAccount(dto.debtorAccount());
        msg.setCreditorName(dto.creditorName());
        msg.setCreditorAccount(dto.creditorAccount());
        msg.setValueDate(valueDate);
        msg.setChargeBearer("SLEV");
        msg.setPayload(xml);
        msg.setMac(mac);
        msg.setSignature(signer.sign(xml));
        msg.setSignKeyVersion(signer.activeVersion());
        msg.setStatus(PDNG);
        msg.setCreatedAt(LocalDateTime.now());
        msg.setUpdatedAt(LocalDateTime.now());

        // 清算机构受理：收款账号以 999 结尾视为账户不存在，直接拒绝；
        // 付款成员先扣账，扣不动再用日间透支额度，额度也不够就排队等资金进来。
        boolean reject = dto.creditorAccount() != null && dto.creditorAccount().endsWith("999");
        String rejectCode = reject ? "AC04" : null;
        String rejectReason = reject ? "收款账户不存在或已销户" : null;
        boolean queued = false;
        DebitOutcome outcome = DebitOutcome.NO_ACCOUNT;
        if (!reject) {
            outcome = settlement.debitPayer(sender, dto.amountMinor(), currency, msgId,
                    dto.creditorName(), dto.creditorAccount());
            queued = outcome == DebitOutcome.INSUFFICIENT;
        }
        if (reject) {
            msg.setStatus(RJCT);
            msg.setRejectCode(rejectCode);
            msg.setRejectReason(rejectReason);
        } else if (queued) {
            msg.setStatus(PDNG);
            msg.setRejectReason("排队等待清算额度");
        } else {
            msg.setStatus(ACSC);
            settlement.creditPayee(receiver, dto.amountMinor(), currency, msgId,
                    dto.debtorName(), dto.debtorAccount());
            if (outcome == DebitOutcome.OVERDRAFT) {
                msg.setRejectReason("日间透支");
            }
        }
        messages.save(msg);
        if (queued) {
            enqueue(msg, sender.getParticipantNo(), receiver.getParticipantNo());
        }

        BankClearingMessage ack = buildAck(msg, reject ? RJCT : queued ? PDNG : ACSC,
                rejectCode, rejectReason);
        messages.save(ack);
        if (reject) {
            tickets.auto("CLEARING", msgId, "清算报文被拒 " + rejectCode,
                    rejectReason == null ? "商户/账户校验未通过" : rejectReason,
                    dto.amountMinor(), currency, "CHB-CN", "P3");
        } else if (ACSC.equals(msg.getStatus())) {
            largeReport(msgId, dto.debtorAccount(), dto.creditorName(), dto.amountMinor(), currency);
        }

        log.info("跨境汇款 {} {} {} {} -> {}, 状态 {}", msgId, currency,
                dto.amountMinor(), sender.getParticipantNo(), receiver.getParticipantNo(), msg.getStatus());
        return new ClearingSendVO(msg, ack, messages.listByRef(msgId), xml, mac,
                System.currentTimeMillis() - start);
    }

    /**
     * 退汇：对已清算的报文发起 camt.056，报文置为 RJCT。
     *
     * @param msgId      原 pacs.008 报文号
     * @param reasonCode 退汇原因码，默认 AC04
     * @return 退汇报文
     */
    @Transactional
    public BankClearingMessage requestReturn(String msgId, String reasonCode) {
        BankClearingMessage origin = require(msgId);
        if (!PAC_008.equals(origin.getMsgType())) {
            throw new BizException("只有客户汇款报文可以退汇，当前类型：" + origin.getMsgType());
        }
        if (!ACSC.equals(origin.getStatus())) {
            throw new BizException("报文当前状态不可退汇：" + origin.getStatus());
        }
        if (origin.getCreatedAt() != null
                && origin.getCreatedAt().plusHours(returnWindowHours).isBefore(LocalDateTime.now())) {
            throw new BizException("退汇时限已过（" + returnWindowHours + " 小时），请走差错工单处理："
                    + origin.getMsgId());
        }
        String code = reasonCode == null || reasonCode.isBlank() ? "AC04" : reasonCode.toUpperCase();
        String msgIdNew = IdGen.next("CAMT");
        String xml = camt056Xml(msgIdNew, origin, code);

        BankClearingMessage cxl = new BankClearingMessage();
        cxl.setMsgId(msgIdNew);
        cxl.setBizMsgId(origin.getBizMsgId());
        cxl.setMsgType(CAMT_056);
        cxl.setSessionNo(sessions.currentSessionNo());
        cxl.setSenderNo(origin.getReceiverNo());
        cxl.setSenderBic(origin.getReceiverBic());
        cxl.setReceiverNo(origin.getSenderNo());
        cxl.setReceiverBic(origin.getSenderBic());
        cxl.setAmountMinor(origin.getAmountMinor());
        cxl.setCurrency(origin.getCurrency());
        cxl.setDebtorName(origin.getDebtorName());
        cxl.setDebtorAccount(origin.getDebtorAccount());
        cxl.setCreditorName(origin.getCreditorName());
        cxl.setCreditorAccount(origin.getCreditorAccount());
        cxl.setValueDate(origin.getValueDate());
        cxl.setChargeBearer(origin.getChargeBearer());
        cxl.setStatus(ACSC);
        cxl.setRefMsgId(origin.getMsgId());
        cxl.setRejectCode(code);
        cxl.setRejectReason(returnReason(code));
        cxl.setPayload(xml);
        cxl.setMac(mac(xml));
        cxl.setSignature(signer.sign(xml));
        cxl.setSignKeyVersion(signer.activeVersion());
        cxl.setCreatedAt(LocalDateTime.now());
        cxl.setUpdatedAt(LocalDateTime.now());
        messages.save(cxl);

        // 退汇申请处理回执：camt.029 告知发起方「已按请求撤销」
        messages.save(buildResolution(cxl, origin));

        origin.setStatus(RJCT);
        origin.setRejectCode(code);
        origin.setRejectReason("退汇：" + returnReason(code));
        origin.setUpdatedAt(LocalDateTime.now());
        messages.updateById(origin);

        // 退汇资金回原路：付款成员入回去，收款成员同步扣回
        participants.findByNo(origin.getSenderNo()).ifPresent(sender ->
                participants.findByNo(origin.getReceiverNo()).ifPresent(receiver ->
                        settlement.reverseReturn(sender, receiver, origin.getAmountMinor(),
                                origin.getCurrency(), origin.getMsgId())));
        log.info("跨境退汇 {} 关联 {}", msgIdNew, msgId);
        tickets.auto("RETURN", msgIdNew, "跨境退汇 " + code,
                "对 " + msgId + " 发起退汇：" + returnReason(code),
                origin.getAmountMinor(), origin.getCurrency(), "CHB-CN", "P2");
        return cxl;
    }

    private BankParticipant requireParticipant(String no, String role) {
        if (no == null || no.isBlank()) {
            throw new BizException(role + "机构号不能为空");
        }
        BankParticipant p = participants.findByNo(no)
                .orElseThrow(() -> new BizException(role + "不是清算成员：" + no));
        if (!"ACTIVE".equals(p.getStatus())) {
            throw new BizException(role + "状态异常：" + p.getStatus());
        }
        return p;
    }

    /** 组装 pacs.008 客户汇款报文。 */
    private String pacs008Xml(String msgId, String bizMsgId, BankParticipant sender, BankParticipant receiver,
                              ClearingMessageDTO dto, String currency, LocalDate valueDate, String remark) {
        String amount = String.format("%.2f", dto.amountMinor() / 100.0);
        return """
                <?xml version="1.0" encoding="UTF-8"?>
                <Document xmlns="urn:iso:std:iso:20022:tech:xsd:pacs.008.001.08">
                  <FIToFICstmrCdtTrf>
                    <GrpHdr>
                      <MsgId>%s</MsgId>
                      <CreDtTm>%s</CreDtTm>
                      <NbOfTxs>1</NbOfTxs>
                      <SttlmInf>
                        <SttlmMtd>CLRG</SttlmMtd>
                        <ClrSys><Cd>%s</Cd></ClrSys>
                      </SttlmInf>
                      <InstgAgt><FinInstnId><BICFI>%s</BICFI></FinInstnId></InstgAgt>
                      <InstdAgt><FinInstnId><BICFI>%s</BICFI></FinInstnId></InstdAgt>
                    </GrpHdr>
                    <CdtTrfTxInf>
                      <PmtId>
                        <InstrId>%s</InstrId>
                        <EndToEndId>%s</EndToEndId>
                      </PmtId>
                      <IntrBkSttlmAmt Ccy="%s">%s</IntrBkSttlmAmt>
                      <IntrBkSttlmDt>%s</IntrBkSttlmDt>
                      <ChrgBr>SLEV</ChrgBr>
                      <Dbtr><Nm>%s</Nm></Dbtr>
                      <DbtrAcct><Id><Othr><Id>%s</Id></Othr></Id></DbtrAcct>
                      <DbtrAgt><FinInstnId><BICFI>%s</BICFI></FinInstnId></DbtrAgt>
                      <CdtrAgt><FinInstnId><BICFI>%s</BICFI></FinInstnId></CdtrAgt>
                      <Cdtr><Nm>%s</Nm></Cdtr>
                      <CdtrAcct><Id><Othr><Id>%s</Id></Othr></Id></CdtrAcct>
                      <RmtInf><Ustrd>%s</Ustrd></RmtInf>
                    </CdtTrfTxInf>
                  </FIToFICstmrCdtTrf>
                </Document>
                """.formatted(msgId, CRE_DT.format(LocalDateTime.now()), clearingSystem,
                sender.getBic(), receiver.getBic(), bizMsgId, bizMsgId, currency, amount, valueDate,
                safe(dto.debtorName()), safe(dto.debtorAccount()), sender.getBic(), receiver.getBic(),
                safe(dto.creditorName()), safe(dto.creditorAccount()), remark);
    }

    /** 组装 pacs.002 支付状态报告。 */
    private BankClearingMessage buildAck(BankClearingMessage origin, String status, String code, String reason) {
        String msgId = IdGen.next("ACK");
        String xml = """
                <?xml version="1.0" encoding="UTF-8"?>
                <Document xmlns="urn:iso:std:iso:20022:tech:xsd:pacs.002.001.10">
                  <FIToFIPmtStsRpt>
                    <GrpHdr>
                      <MsgId>%s</MsgId>
                      <CreDtTm>%s</CreDtTm>
                    </GrpHdr>
                    <TxInfAndSts>
                      <OrgnlGrpInf><OrgnlMsgId>%s</OrgnlMsgId><OrgnlMsgNmId>pacs.008.001.08</OrgnlMsgNmId></OrgnlGrpInf>
                      <OrgnlInstrId>%s</OrgnlInstrId>
                      <TxSts>%s</TxSts>
                      %s
                    </TxInfAndSts>
                  </FIToFIPmtStsRpt>
                </Document>
                """.formatted(msgId, CRE_DT.format(LocalDateTime.now()), origin.getMsgId(),
                origin.getBizMsgId(), status,
                code == null ? "" : "<StsRsnInf><Rsn><Cd>" + code + "</Cd></Rsn><AddtlInf>" + reason + "</AddtlInf></StsRsnInf>");

        BankClearingMessage ack = new BankClearingMessage();
        ack.setMsgId(msgId);
        ack.setBizMsgId(origin.getBizMsgId());
        ack.setMsgType(PAC_002);
        ack.setSessionNo(origin.getSessionNo());
        ack.setSenderNo(origin.getReceiverNo());
        ack.setSenderBic(origin.getReceiverBic());
        ack.setReceiverNo(origin.getSenderNo());
        ack.setReceiverBic(origin.getSenderBic());
        ack.setAmountMinor(origin.getAmountMinor());
        ack.setCurrency(origin.getCurrency());
        ack.setValueDate(origin.getValueDate());
        ack.setStatus(status);
        ack.setRefMsgId(origin.getMsgId());
        ack.setRejectCode(code);
        ack.setRejectReason(reason);
        ack.setPayload(xml);
        ack.setMac(mac(xml));
        ack.setSignature(signer.sign(xml));
        ack.setSignKeyVersion(signer.activeVersion());
        ack.setCreatedAt(LocalDateTime.now());
        ack.setUpdatedAt(LocalDateTime.now());
        return ack;
    }

    /** 组装 camt.029 退汇处理回执：告知发起行「已按请求撤销」。 */
    private BankClearingMessage buildResolution(BankClearingMessage cxl, BankClearingMessage origin) {
        String msgId = IdGen.next("RSL");
        String xml = """
                <?xml version="1.0" encoding="UTF-8"?>
                <Document xmlns="urn:iso:std:iso:20022:tech:xsd:camt.029.001.09">
                  <RsltnOfInvstgtn>
                    <Assgnmt>
                      <Id>%s</Id>
                      <CreDtTm>%s</CreDtTm>
                      <Assgnr><Agt><FinInstnId><BICFI>%s</BICFI></FinInstnId></Agt></Assgnr>
                      <Assgne><Agt><FinInstnId><BICFI>%s</BICFI></FinInstnId></Agt></Assgne>
                    </Assgnmt>
                    <Sts>ACSC</Sts>
                    <CxlDtls>
                      <TxInfAndSts>
                        <OrgnlGrpInf><OrgnlMsgId>%s</OrgnlMsgId><OrgnlMsgNmId>camt.056.001.08</OrgnlMsgNmId></OrgnlGrpInf>
                        <OrgnlInstrId>%s</OrgnlInstrId>
                        <TxSts>ACSC</TxSts>
                      </TxInfAndSts>
                    </CxlDtls>
                  </RsltnOfInvstgtn>
                </Document>
                """.formatted(msgId, CRE_DT.format(LocalDateTime.now()), cxl.getSenderBic(),
                cxl.getReceiverBic(), cxl.getMsgId(), origin.getBizMsgId());

        BankClearingMessage res = new BankClearingMessage();
        res.setMsgId(msgId);
        res.setBizMsgId(origin.getBizMsgId());
        res.setMsgType(CAMT_029);
        res.setSessionNo(cxl.getSessionNo());
        res.setSenderNo(cxl.getSenderNo());
        res.setSenderBic(cxl.getSenderBic());
        res.setReceiverNo(cxl.getReceiverNo());
        res.setReceiverBic(cxl.getReceiverBic());
        res.setAmountMinor(origin.getAmountMinor());
        res.setCurrency(origin.getCurrency());
        res.setValueDate(origin.getValueDate());
        res.setStatus(ACSC);
        res.setRefMsgId(cxl.getMsgId());
        res.setPayload(xml);
        res.setMac(mac(xml));
        res.setSignature(signer.sign(xml));
        res.setSignKeyVersion(signer.activeVersion());
        res.setCreatedAt(LocalDateTime.now());
        res.setUpdatedAt(LocalDateTime.now());
        return res;
    }

    /** 组装 camt.056 退汇申请。 */
    private String camt056Xml(String msgId, BankClearingMessage origin, String code) {
        return """
                <?xml version="1.0" encoding="UTF-8"?>
                <Document xmlns="urn:iso:std:iso:20022:tech:xsd:camt.056.001.08">
                  <FIToFIPmtCxlReq>
                    <Assgnmt>
                      <Id>%s</Id>
                      <CreDtTm>%s</CreDtTm>
                      <Assgnr><Agt><FinInstnId><BICFI>%s</BICFI></FinInstnId></Agt></Assgnr>
                      <Assgne><Agt><FinInstnId><BICFI>%s</BICFI></FinInstnId></Agt></Assgne>
                    </Assgnmt>
                    <Undrlyg>
                      <TxInf>
                        <OrgnlGrpInf><OrgnlMsgId>%s</OrgnlMsgId><OrgnlMsgNmId>pacs.008.001.08</OrgnlMsgNmId></OrgnlGrpInf>
                        <OrgnlInstrId>%s</OrgnlInstrId>
                        <CxlRsnInf><Rsn><Cd>%s</Cd></Rsn><AddtlInf>%s</AddtlInf></CxlRsnInf>
                      </TxInf>
                    </Undrlyg>
                  </FIToFIPmtCxlReq>
                </Document>
                """.formatted(msgId, CRE_DT.format(LocalDateTime.now()), origin.getReceiverBic(),
                origin.getSenderBic(), origin.getMsgId(), origin.getBizMsgId(), code, returnReason(code));
    }

    /** HMAC-SHA256 取前 16 位十六进制作为报文鉴别码（演示口径，生产按清算机构规范做 MAC/签名）。 */
    private String mac(String payload) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(macKey.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            byte[] raw = mac.doFinal(payload.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(raw).substring(0, 16).toUpperCase();
        } catch (Exception e) {
            throw new BizException("报文鉴别码计算失败：" + e.getMessage());
        }
    }

    /** 大额报送：达到阈值自动生成待报记录，失败只记日志不影响清算。 */
    private void largeReport(String msgId, String accountNo, String counterparty, Long amountMinor, String currency) {
        try {
            compliance.reportLarge("CLEARING", msgId, accountNo, counterparty, amountMinor, currency);
        } catch (Exception e) {
            log.warn("大额报送生成失败 {}：{}", msgId, e.getMessage());
        }
    }

    /** 退汇原因码字典（ISO 20022 ExternalStatusReason1Code 常用项）。 */
    private String returnReason(String code) {
        return switch (code) {
            case "AC01" -> "账号格式不正确";
            case "AC04" -> "账号已关闭";
            case "AC06" -> "账户被冻结";
            case "AM04" -> "余额不足";
            case "BE01" -> "收款人信息与账户不符";
            case "RC01" -> "银行标识错误";
            default -> "退汇";
        };
    }

    private String safe(String s) {
        if (s == null) {
            return "";
        }
        return s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
    }
}
