package com.chaibank.acquiring.service;

import com.chaibank.account.dto.DepositDTO;
import com.chaibank.account.entity.BankAccount;
import com.chaibank.account.repository.BankAccountRepository;
import com.chaibank.acquiring.dto.ChargebackDTO;
import com.chaibank.acquiring.entity.CardAuth;
import com.chaibank.acquiring.entity.CardChargeback;
import com.chaibank.acquiring.repository.CardAuthRepository;
import com.chaibank.acquiring.repository.CardChargebackRepository;
import com.chaibank.common.BizException;
import com.chaibank.common.Enums;
import com.chaibank.common.IdGen;
import com.chaibank.common.notify.PartnerEvent;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 拒付域：发卡行发起 → 收单行接受或申驳 → 申驳后仲裁。
 *
 * <p>拒付只在「成立」时动账：资金从收单行回到发卡行，落到该法人的清算资金池；
 * 申驳、仲裁失败都不动账，只推状态。每张拒付单都带一份 8583 域映射报文与鉴别码，
 * 用于跟卡组织对账时逐笔核对。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ChargebackService {

    /** 收单行出账的业务类型。 */
    private static final String BIZ_CB_DEBIT = Enums.BizType.CARD_CHARGEBACK_DEBIT.name();

    private final CardAuthRepository auths;
    private final CardChargebackRepository chargebacks;
    private final BankAccountRepository accounts;
    private final CardService cards;
    private final com.chaibank.acquiring.service.CardDictionaryService dictionary;
    private final com.chaibank.account.service.BankAccountService accountService;
    private final com.chaibank.account.mapper.BankAccountMapper accountMapper;
    private final com.chaibank.account.repository.BankTxnRepository txns;
    private final ObjectMapper objectMapper;
    private final com.chaibank.ops.ticket.service.TicketService tickets;
    /** 拒付发起后要主动通知收单机构，由门户层负责投递与签名。 */
    private final ApplicationEventPublisher events;

    /** 收单行（ChaiPay）在本行的清算账户，拒付出资方。 */
    @Value("${chaibank.chargeback.acquirer-account:6217000000000001}")
    private String acquirerAccount;

    /** 报文鉴别码密钥，演示明文。 */
    @Value("${chaibank.clearing.mac-key:0123456789ABCDEF0123456789ABCDEF}")
    private String macKey;

    /** 拒付单列表。 */
    public List<CardChargeback> list(String status, int limit) {
        return chargebacks.listRecent(status, limit);
    }

    /** 按单号取，不存在报错。 */
    public CardChargeback require(String chargebackNo) {
        return chargebacks.findByNo(chargebackNo)
                .orElseThrow(() -> new BizException("拒付单不存在：" + chargebackNo));
    }

    /**
     * 发卡行发起拒付。
     *
     * @param dto 拒付要素
     * @return 拒付单（含报文与 MAC）
     */
    @Transactional
    public CardChargeback raise(ChargebackDTO dto) {
        CardAuth auth = auths.findByAuthNo(dto.authNo())
                .orElseThrow(() -> new BizException("原授权不存在：" + dto.authNo()));
        String code = dto.reasonCode() == null ? "" : dto.reasonCode().trim();
        // 原因码口径与答复时限都取字典，不再写死在代码里
        com.chaibank.acquiring.entity.ChargebackReason reason = dictionary.requireReason(null, code);
        if (dto.amountMinor() > auth.getAmountMinor()) {
            throw new BizException("拒付金额不能超过原授权金额 " + auth.getAmountMinor() / 100.0);
        }
        if (!Enums.AuthResult.APPROVED.name().equals(auth.getResult())) {
            throw new BizException("原授权未批准，不能拒付：" + auth.getAuthNo());
        }
        List<CardChargeback> history = chargebacks.listByAuth(auth.getAuthNo());
        boolean inflight = history.stream().anyMatch(c -> Enums.ChargebackStatus.INITIATED.name().equals(c.getStatus())
                || Enums.ChargebackStatus.REJECTED.name().equals(c.getStatus()));
        if (inflight) {
            throw new BizException("该授权已有在途拒付，先答复再发起新的：" + auth.getAuthNo());
        }
        long used = history.stream().filter(c -> !Enums.ChargebackStatus.CLOSED.name().equals(c.getStatus()))
                .mapToLong(CardChargeback::getAmountMinor).sum();
        if (used + dto.amountMinor() > auth.getAmountMinor()) {
            throw new BizException("累计拒付金额超过原授权金额，已用 " + used / 100.0
                    + "，本次 " + dto.amountMinor() / 100.0);
        }
        String no = IdGen.next("CB");
        String payload = payload(no, auth, dto.amountMinor(), code);

        CardChargeback cb = new CardChargeback();
        cb.setChargebackNo(no);
        cb.setAuthNo(auth.getAuthNo());
        cb.setCardNoMasked(auth.getCardNoMasked());
        cb.setMerchantName(auth.getMerchantName());
        cb.setAmountMinor(dto.amountMinor());
        cb.setCurrency(auth.getCurrency());
        cb.setOrgNo(auth.getOrgNo());
        cb.setReasonCode(code);
        cb.setReasonText(dto.reasonText() == null || dto.reasonText().isBlank()
                ? reason.getName() : dto.reasonText());
        cb.setStage(Enums.ChargebackStage.FIRST.name());
        cb.setStatus(Enums.ChargebackStatus.INITIATED.name());
        cb.setDueDate(LocalDate.now().plusDays(reason.getDueDays() == null ? 7 : reason.getDueDays()));
        cb.setPayload(payload);
        cb.setMac(mac(payload));
        cb.setCreatedAt(LocalDateTime.now());
        cb.setUpdatedAt(LocalDateTime.now());
        chargebacks.save(cb);
        // 发起即冻结收单行头寸：钱还在账上，但不能再被别处用掉
        hold(cb);
        tickets.auto("CHARGEBACK", no, "拒付受理 " + code,
                "持卡人 " + cb.getCardNoMasked() + " 对 " + auth.getAuthNo() + " 发起拒付：" + cb.getReasonText(),
                cb.getAmountMinor(), cb.getCurrency(), cb.getOrgNo(), "P1");
        log.info("拒付发起 {} 授权 {} 金额 {} 原因 {}", no, auth.getAuthNo(), dto.amountMinor(), code);
        // 同步应答只回给调用方；收单机构真正要处理的是这条反向通知
        events.publishEvent(new PartnerEvent("CHARGEBACK.RAISED", no, Map.of(
                "chargebackNo", no,
                "authNo", auth.getAuthNo(),
                "amountMinor", cb.getAmountMinor(),
                "currency", cb.getCurrency() == null ? "" : cb.getCurrency(),
                "reasonCode", code,
                "reasonText", cb.getReasonText() == null ? "" : cb.getReasonText(),
                "merchantName", cb.getMerchantName() == null ? "" : cb.getMerchantName(),
                "dueDate", cb.getDueDate() == null ? "" : cb.getDueDate().toString())));
        return cb;
    }

    /**
     * 收单行接受拒付：状态置 ACCEPTED，资金回到发卡行清算资金池。
     *
     * @param chargebackNo 拒付单号
     * @return 拒付单
     */
    @Transactional
    public CardChargeback accept(String chargebackNo) {
        CardChargeback cb = require(chargebackNo);
        requireStage(cb, Enums.ChargebackStatus.INITIATED.name(), Enums.ChargebackStage.FIRST.name());
        settle(cb);
        cb.setStatus(Enums.ChargebackStatus.ACCEPTED.name());
        cb.setUpdatedAt(LocalDateTime.now());
        chargebacks.updateById(cb);
        log.info("拒付成立 {} 入账 {}", cb.getChargebackNo(), cb.getSettleRef());
        return cb;
    }

    /**
     * 收单行申驳：状态置 REJECTED，进入 REPRESENTMENT 阶段，不动账。
     *
     * @param chargebackNo 拒付单号
     * @param reason       申驳理由
     * @return 拒付单
     */
    @Transactional
    public CardChargeback reject(String chargebackNo, String reason) {
        CardChargeback cb = require(chargebackNo);
        requireStage(cb, Enums.ChargebackStatus.INITIATED.name(), Enums.ChargebackStage.FIRST.name());
        // 字典里标了不可申驳的（如重复处理），收单行只能接受
        com.chaibank.acquiring.entity.ChargebackReason dict = dictionary.requireReason(null, cb.getReasonCode());
        if (dict.getRepresentable() != null && dict.getRepresentable() == 0) {
            throw new BizException("原因码 " + cb.getReasonCode() + "（" + dict.getName() + "）不允许申驳");
        }
        cb.setStage(Enums.ChargebackStage.REPRESENTMENT.name());
        cb.setStatus(Enums.ChargebackStatus.REJECTED.name());
        // 申驳意味着收单行不认，冻结资金先释放
        release(cb);
        cb.setReasonText((cb.getReasonText() == null ? "" : cb.getReasonText() + "；")
                + "收单行申驳：" + (reason == null || reason.isBlank() ? "交易凭证有效" : reason));
        cb.setUpdatedAt(LocalDateTime.now());
        chargebacks.updateById(cb);
        log.info("拒付申驳 {}", chargebackNo);
        return cb;
    }

    /**
     * 发卡行仲裁：胜诉则拒付成立并动账，败诉置 CLOSED。
     *
     * @param chargebackNo 拒付单号
     * @param issuerWin    发卡行是否胜诉
     * @return 拒付单
     */
    @Transactional
    public CardChargeback arbitrate(String chargebackNo, boolean issuerWin) {
        CardChargeback cb = require(chargebackNo);
        if (!Enums.ChargebackStatus.REJECTED.name().equals(cb.getStatus())
                || !Enums.ChargebackStage.REPRESENTMENT.name().equals(cb.getStage())) {
            throw new BizException("当前状态不可仲裁：" + cb.getStage() + "/" + cb.getStatus());
        }
        cb.setStage(Enums.ChargebackStage.ARBITRATION.name());
        if (issuerWin) {
            settle(cb);
            cb.setStatus(Enums.ChargebackStatus.ARBITRATED.name());
        } else {
            release(cb);
            cb.setStatus(Enums.ChargebackStatus.CLOSED.name());
        }
        cb.setUpdatedAt(LocalDateTime.now());
        chargebacks.updateById(cb);
        log.info("拒付仲裁 {} 发卡行{}", chargebackNo, issuerWin ? "胜诉" : "败诉");
        return cb;
    }

    /** 拒付成立：收单行出账、发卡行入账，按拒付单号幂等。 */
    private void settle(CardChargeback cb) {
        BankAccount pool = accounts.listByOrg(cb.getOrgNo()).stream()
                .filter(a -> "SETTLE_POOL".equals(a.getAccountType()))
                .findFirst()
                .orElseThrow(() -> new BizException("法人 " + cb.getOrgNo() + " 没有清算资金池账户"));
        release(cb);
        // 收单行腿：先冻再扣，冻结已释放，这里直接扣余额
        if (!txns.existsByRef(acquirerAccount, BIZ_CB_DEBIT, cb.getChargebackNo())) {
            if (accountMapper.debitIfEnough(acquirerAccount, cb.getAmountMinor()) == 0) {
                throw new BizException("收单行清算账户头寸不足，拒付不能成立：" + acquirerAccount);
            }
            BankAccount payer = accounts.findByAccountNo(acquirerAccount).orElseThrow();
            write(acquirerAccount, "DEBIT", cb.getAmountMinor(), payer.getBalanceMinor(), cb.getCurrency(),
                    BIZ_CB_DEBIT, cb.getMerchantName(), null, cb.getChargebackNo(),
                    "拒付出账 " + cb.getChargebackNo());
        }
        accountService.deposit(new DepositDTO(pool.getAccountNo(), cb.getAmountMinor(), cb.getCurrency(),
                cb.getChargebackNo(), "CARD_CHARGEBACK", cb.getMerchantName(), "拒付入账 " + cb.getReasonCode()));
        // 持卡人腿：钱实际退回卡片，贷记卡回补额度、借记卡回补余额
        CardAuth auth = auths.findByAuthNo(cb.getAuthNo()).orElse(null);
        boolean cardCharged = auth != null && (Enums.AuthType.AUTH.name().equals(auth.getAuthType())
                || (auth.getCapturedMinor() != null && auth.getCapturedMinor() > 0));
        if (cardCharged) {
            cards.locateByMasked(cb.getCardNoMasked()).ifPresent(card -> {
                cards.refund(card, cb.getAmountMinor());
                log.info("拒付退款入卡 {} 金额 {}", card.getCardNoMasked(), cb.getAmountMinor());
            });
        }
        cb.setSettleRef("CBK" + cb.getChargebackNo());
    }

    /** 发起时冻结收单行可用头寸。 */
    private void hold(CardChargeback cb) {
        if (accountMapper.freeze(acquirerAccount, cb.getAmountMinor()) == 0) {
            throw new BizException("收单行清算头寸不足，无法受理拒付：" + acquirerAccount);
        }
        cb.setHoldMinor(cb.getAmountMinor());
        chargebacks.updateById(cb);
        log.info("拒付冻结 {} 金额 {}", cb.getChargebackNo(), cb.getAmountMinor());
    }

    /** 解冻（接受成立时按已冻结额释放、申驳与败诉同理）。 */
    private void release(CardChargeback cb) {
        long held = cb.getHoldMinor() == null ? 0L : cb.getHoldMinor();
        if (held <= 0) {
            return;
        }
        accountMapper.unfreeze(acquirerAccount, held);
        cb.setHoldMinor(0L);
    }

    /** 记一行流水，余额取最新账面。 */
    private void write(String accountNo, String direction, long amountMinor, long balanceAfter, String currency,
                       String bizType, String cpName, String cpAccount, String refNo, String remark) {
        com.chaibank.account.entity.BankTxn txn = new com.chaibank.account.entity.BankTxn();
        txn.setTxnNo(IdGen.next("BTX"));
        txn.setAccountNo(accountNo);
        txn.setDirection(direction);
        txn.setAmountMinor(amountMinor);
        txn.setBalanceAfterMinor(balanceAfter);
        txn.setCurrency(currency);
        txn.setBizType(bizType);
        txn.setCounterpartyName(cpName);
        txn.setCounterpartyAccount(cpAccount);
        txn.setRefNo(refNo);
        txn.setRemark(remark);
        txn.setOccurredAt(LocalDateTime.now());
        txn.setCreatedAt(LocalDateTime.now());
        txns.save(txn);
    }

    private void requireStage(CardChargeback cb, String status, String stage) {
        if (!status.equals(cb.getStatus()) || !stage.equals(cb.getStage())) {
            throw new BizException("当前状态不可操作：" + cb.getStage() + "/" + cb.getStatus());
        }
    }

    /** 组拒付报文：ISO 8583 域映射成 JSON，MTI 1442 表示拒付通知。 */
    private String payload(String chargebackNo, CardAuth auth, long amountMinor, String code) {
        Map<String, Object> de = new LinkedHashMap<>();
        de.put("MTI", "1442");
        de.put("DE2", auth.getCardNoMasked());
        de.put("DE3", "200000");
        de.put("DE4", String.format("%012d", amountMinor));
        de.put("DE11", chargebackNo.substring(Math.max(0, chargebackNo.length() - 6)));
        de.put("DE37", auth.getAuthNo());
        de.put("DE41", auth.getOrgNo());
        de.put("DE49", "USD".equalsIgnoreCase(auth.getCurrency()) ? "840" : "156");
        de.put("DE63", code);
        de.put("DE72", chargebackNo);
        try {
            return objectMapper.writeValueAsString(de);
        } catch (Exception e) {
            throw new BizException("拒付报文组装失败：" + e.getMessage());
        }
    }

    /** 报文鉴别码：HMAC-SHA256 取前 16 位十六进制。 */
    private String mac(String payload) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(macKey.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            return HexFormat.of().formatHex(mac.doFinal(payload.getBytes(StandardCharsets.UTF_8)))
                    .substring(0, 16).toUpperCase();
        } catch (Exception e) {
            throw new BizException("报文鉴别码计算失败：" + e.getMessage());
        }
    }
}