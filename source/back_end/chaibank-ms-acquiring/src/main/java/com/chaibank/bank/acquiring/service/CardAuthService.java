package com.chaibank.acquiring.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.chaibank.acquiring.dto.CardAuthDTO;
import com.chaibank.acquiring.entity.CardAuth;
import com.chaibank.acquiring.iso.Iso8583Codec;
import com.chaibank.acquiring.iso.IsoAuthMessages;
import com.chaibank.acquiring.repository.CardAuthRepository;
import com.chaibank.acquiring.vo.AuthVO;
import com.chaibank.common.BizException;
import com.chaibank.common.Enums;
import com.chaibank.common.IdGen;
import com.chaibank.org.entity.BankOrg;
import com.chaibank.org.service.BankOrgService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

/**
 * 发卡行授权域：按卡号尾号给出可复现的应答，便于收单侧构造各类失败场景。
 *
 * <p>规则故意做得确定而不是随机：同一张卡永远得到同一个结果，
 * 收单方写回归用例时不用猜「这次为什么又被拒」。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class CardAuthService {

    /** 单笔授权上限（分）：5000 元。 */
    private static final long SINGLE_LIMIT_MINOR = 500_000;
    /** 触发 3DS 的金额门槛（分）：1000 元。 */
    private static final long THREE_DS_THRESHOLD_MINOR = 100_000;

    private final CardAuthRepository auths;
    private final BankOrgService orgs;
    private final CardService cards;

    /**
     * 受理授权：按 requestId 幂等，重复请求返回首次结果。
     *
     * @param dto 入参
     * @return 应答
     */
    public AuthVO authorize(CardAuthDTO dto) {
        return authorize(dto, "AUTH");
    }

    /**
     * 预授权：先冻结额度，后续按实际金额请款或整笔撤销。
     *
     * @param dto 入参
     * @return 应答，批准时 lifecycle=OPEN
     */
    public AuthVO preAuthorize(CardAuthDTO dto) {
        return authorize(dto, "PRE_AUTH");
    }

    private AuthVO authorize(CardAuthDTO dto, String authType) {
        var existing = auths.findByRequestId(dto.requestId());
        if (existing.isPresent()) {
            log.info("授权重复请求，按幂等返回：{}", dto.requestId());
            return toVO(existing.get());
        }
        String digits = dto.cardNo().replaceAll("\\s", "");
        if (!digits.matches("\\d{13,19}")) {
            throw new BizException("卡号格式不正确");
        }
        CardAuth auth = new CardAuth();
        auth.setAuthNo(IdGen.next("AUT"));
        auth.setRequestId(dto.requestId());
        auth.setCardNoMasked(mask(digits));
        auth.setCardBin(digits.substring(0, 6));
        // BIN 决定这笔走境内行还是境外行，两家法人规则不同
        BankOrg org = orgs.resolveByBin(auth.getCardBin());
        auth.setOrgNo(org.getOrgNo());
        auth.setAmountMinor(dto.amountMinor());
        auth.setCurrency(dto.currency());
        auth.setMerchantName(dto.merchantName());
        auth.setMcc(dto.mcc());
        auth.setChannel(dto.channel() == null || dto.channel().isBlank() ? "ECOM" : dto.channel());
        auth.setThreeDs(0);
        auth.setAuthType(authType);
        auth.setCapturedMinor(0L);
        auth.setLifecycle("NONE");
        auth.setCreatedAt(LocalDateTime.now());
        decide(auth, digits, dto.amountMinor(), org);
        if ("PRE_AUTH".equals(authType) && Enums.AuthResult.APPROVED.name().equals(auth.getResult())) {
            auth.setLifecycle("OPEN");
        }
        attachIso(auth);
        auths.save(auth);
        return toVO(auth);
    }

    /**
     * 请款：把预授权的冻结额度转成实际扣款，支持部分请款多次累计。
     *
     * <p>请款金额不能超过「预授权金额 - 已请款」，超了直接拒——
     * 真实卡组织对超额请款也是硬拒，不给你改单的机会。
     *
     * @param authNo      预授权流水号
     * @param amountMinor 本次请款金额（分），空或 0 表示请剩余全额
     * @return 请款流水应答
     */
    public AuthVO capture(String authNo, Long amountMinor) {
        CardAuth hold = requirePreAuth(authNo);
        long captured = hold.getCapturedMinor() == null ? 0 : hold.getCapturedMinor();
        long remaining = hold.getAmountMinor() - captured;
        long amount = amountMinor == null || amountMinor <= 0 ? remaining : amountMinor;
        if (amount <= 0) {
            throw new BizException("该预授权已无可请款余额");
        }
        if (amount > remaining) {
            throw new BizException("请款金额超过预授权可用余额，剩余 " + remaining + " 分");
        }
        CardAuth cap = new CardAuth();
        cap.setAuthNo(IdGen.next("AUT"));
        cap.setRequestId("CAP-" + authNo + "-" + (captured + amount));
        cap.setCardNoMasked(hold.getCardNoMasked());
        cap.setCardBin(hold.getCardBin());
        cap.setOrgNo(hold.getOrgNo());
        cap.setAmountMinor(amount);
        cap.setCurrency(hold.getCurrency());
        cap.setMerchantName(hold.getMerchantName());
        cap.setMcc(hold.getMcc());
        cap.setChannel(hold.getChannel());
        cap.setThreeDs(0);
        cap.setAuthType("CAPTURE");
        cap.setRelatedAuthNo(authNo);
        cap.setCapturedMinor(0L);
        cap.setLifecycle("NONE");
        cap.setResult(Enums.AuthResult.APPROVED.name());
        cap.setResponseCode("00");
        cap.setResponseMsg("请款成功，实际扣款 " + amount + " 分");
        cap.setCreatedAt(LocalDateTime.now());
        attachIso(cap);
        // 请款即实扣：借记卡扣余额、贷记卡占额度，扣不动整笔回滚
        cards.locateByMasked(hold.getCardNoMasked()).ifPresent(card -> {
            if (!cards.spend(card, amount)) {
                throw new BizException("卡余额不足，请款失败：" + hold.getCardNoMasked());
            }
        });
        auths.save(cap);

        long newCaptured = captured + amount;
        hold.setCapturedMinor(newCaptured);
        hold.setLifecycle(newCaptured >= hold.getAmountMinor() ? "CLOSED" : "PARTIAL");
        hold.setResponseMsg("预授权已请款 " + newCaptured + " 分，剩余 " + (hold.getAmountMinor() - newCaptured) + " 分");
        auths.updateById(hold);
        return toVO(cap);
    }

    /**
     * 撤销：预授权未请款部分释放，直接授权则整笔冲正。
     *
     * @param authNo 授权流水号
     * @return 撤销后的授权
     */
    public AuthVO voidAuth(String authNo) {
        CardAuth auth = auths.findByAuthNo(authNo)
                .orElseThrow(() -> new BizException("授权流水不存在：" + authNo));
        if ("CAPTURE".equals(auth.getAuthType())) {
            throw new BizException("请款流水不能撤销，请对预授权发起撤销");
        }
        if ("VOIDED".equals(auth.getLifecycle())) {
            throw new BizException("该笔已撤销，不能重复撤销");
        }
        if ("CLOSED".equals(auth.getLifecycle())) {
            throw new BizException("该笔已全额请款结清，不能撤销");
        }
        if (!Enums.AuthResult.APPROVED.name().equals(auth.getResult())) {
            throw new BizException("只有已批准的授权可以撤销，当前结果：" + auth.getResult());
        }
        auth.setLifecycle("VOIDED");
        auth.setResponseCode("00");
        attachVoidIso(auth, "00");
        // 撤销要把已经扣走的钱退回卡上：直接授权退全额，预授权退已请款部分
        long already = auth.getCapturedMinor() == null ? 0L : auth.getCapturedMinor();
        long refund = "AUTH".equals(auth.getAuthType()) ? auth.getAmountMinor() : already;
        cards.locateByMasked(auth.getCardNoMasked()).ifPresent(card -> cards.refund(card, refund));
        auth.setResponseMsg("已撤销，释放冻结额度 " + (auth.getAmountMinor()
                - (auth.getCapturedMinor() == null ? 0 : auth.getCapturedMinor())) + " 分");
        auths.updateById(auth);
        return toVO(auth);
    }

    /** 3DS 挑战结果回填：批准或拒绝。 */
    public AuthVO resolveChallenge(String authNo, boolean approve) {
        CardAuth auth = auths.findByAuthNo(authNo)
                .orElseThrow(() -> new BizException("授权流水不存在：" + authNo));
        if (!Enums.AuthResult.THREE_DS.name().equals(auth.getResult())) {
            throw new BizException("该笔授权不需要 3DS 挑战，当前结果：" + auth.getResult());
        }
        if (approve) {
            auth.setResult(Enums.AuthResult.APPROVED.name());
            auth.setResponseCode("00");
            auth.setResponseMsg("3DS 认证通过，授权批准");
            if ("PRE_AUTH".equals(auth.getAuthType())) {
                auth.setLifecycle("OPEN");
            } else {
                // 直接消费在 3DS 通过后才扣卡
                cards.locateByMasked(auth.getCardNoMasked()).ifPresent(card -> {
                    if (!cards.spend(card, auth.getAmountMinor())) {
                        throw new BizException("卡余额不足，授权失败：" + auth.getCardNoMasked());
                    }
                });
            }
        } else {
            auth.setResult(Enums.AuthResult.DECLINED.name());
            auth.setResponseCode("05");
            auth.setResponseMsg("3DS 认证失败，发卡行拒绝");
        }
        auth.setIsoResponse(IsoAuthMessages.response(auth.getAuthNo(), auth.getCardNoMasked(), auth.getAmountMinor(),
                auth.getCurrency(), auth.getMerchantName(), auth.getMcc(), auth.getChannel(), auth.getResponseCode()));
        auths.updateById(auth);
        return toVO(auth);
    }

    /**
     * 报文详情：请求/响应原文 + 逐域解析，排查「卡组织到底回了什么」用。
     *
     * @param authNo 授权流水号
     * @return 报文视图
     */
    public IsoView isoOf(String authNo) {
        CardAuth auth = auths.findByAuthNo(authNo)
                .orElseThrow(() -> new BizException("授权流水不存在：" + authNo));
        return new IsoView(auth.getAuthNo(), auth.getMti(), auth.getIsoRequest(), auth.getIsoResponse(),
                Iso8583Codec.unpack(auth.getIsoRequest()), Iso8583Codec.unpack(auth.getIsoResponse()));
    }

    /** 取预授权并校验状态。 */
    private CardAuth requirePreAuth(String authNo) {
        CardAuth auth = auths.findByAuthNo(authNo)
                .orElseThrow(() -> new BizException("授权流水不存在：" + authNo));
        if (!"PRE_AUTH".equals(auth.getAuthType())) {
            throw new BizException("该笔不是预授权，不能请款：" + authNo);
        }
        if (!Enums.AuthResult.APPROVED.name().equals(auth.getResult())) {
            throw new BizException("预授权未批准，不能请款，当前结果：" + auth.getResult());
        }
        if ("VOIDED".equals(auth.getLifecycle()) || "CLOSED".equals(auth.getLifecycle())) {
            throw new BizException("预授权已" + ("VOIDED".equals(auth.getLifecycle()) ? "撤销" : "结清") + "，不能请款");
        }
        return auth;
    }

    /** 最近授权流水，观察台轮询用。 */
    public List<CardAuth> recent(int limit) {
        return auths.listRecent(Math.min(Math.max(limit, 1), 200));
    }

    /** 当日授权统计：[总数, 批准数, 3DS 数]。 */
    public long[] todayStats() {
        LocalDateTime start = LocalDate.now().atStartOfDay();
        long total = auths.count(Wrappers.<CardAuth>lambdaQuery().ge(CardAuth::getCreatedAt, start));
        long approved = auths.count(Wrappers.<CardAuth>lambdaQuery()
                .ge(CardAuth::getCreatedAt, start).eq(CardAuth::getResult, Enums.AuthResult.APPROVED.name()));
        long threeDs = auths.count(Wrappers.<CardAuth>lambdaQuery()
                .ge(CardAuth::getCreatedAt, start).eq(CardAuth::getResult, Enums.AuthResult.THREE_DS.name()));
        return new long[]{total, approved, threeDs};
    }

    /**
     * 按卡号尾号与金额给出结果；境外法人对 ECOM 一律要求 3DS（当地监管口径更严）。
     *
     * @param auth        授权流水
     * @param digits      卡号明文，仅用于取尾号
     * @param amountMinor 金额（分）
     * @param org         发卡法人
     */
    private void decide(CardAuth auth, String digits, long amountMinor, BankOrg org) {
        String tail = digits.substring(digits.length() - 4);
        auth.setResponseCode("00");
        auth.setResult(Enums.AuthResult.APPROVED.name());
        auth.setResponseMsg("授权批准");
        switch (tail) {
            case "0000" -> decline(auth, "14", "卡号无效");
            case "0002" -> decline(auth, "51", "余额不足");
            case "0005" -> decline(auth, "05", "不予承兑，请联系发卡行");
            case "0091" -> decline(auth, "91", "发卡行系统不可用");
            default -> decideByCard(auth, digits, amountMinor, org);
        }
    }

    /**
     * 有卡档的按卡档判：状态、有效期、单笔限额、币种、余额/额度；
     * 库里没有这张卡时退回「按 BIN + 金额」的演示口径，便于收单侧造场景。
     *
     * @param auth        授权流水
     * @param digits      卡号明文
     * @param amountMinor 金额（分）
     * @param org         BIN 归属法人
     */
    private void decideByCard(CardAuth auth, String digits, long amountMinor, BankOrg org) {
        boolean ecom = "ECOM".equals(auth.getChannel());
        var cardOpt = cards.locate(digits);
        long single = SINGLE_LIMIT_MINOR;
        long threshold = THREE_DS_THRESHOLD_MINOR;
        if (cardOpt.isPresent()) {
            var card = cardOpt.get();
            if (Enums.CardStatus.FROZEN.name().equals(card.getStatus())) {
                decline(auth, "41", "卡片已冻结，请联系发卡行");
                return;
            }
            if (Enums.CardStatus.CLOSED.name().equals(card.getStatus())) {
                decline(auth, "14", "卡号无效");
                return;
            }
            if (cards.expired(card)) {
                decline(auth, "54", "卡片已过期");
                return;
            }
            if (card.getCurrency() != null && !card.getCurrency().equalsIgnoreCase(auth.getCurrency())) {
                decline(auth, "13", "币种与卡片不一致");
                return;
            }
            single = card.getSingleLimitMinor() == null ? single : card.getSingleLimitMinor();
            threshold = card.getThreeDsThresholdMinor() == null ? threshold : card.getThreeDsThresholdMinor();
        }
        if (amountMinor > single) {
            decline(auth, "61", "超出单笔限额");
            return;
        }
        if (cardOpt.isPresent()) {
            var card = cardOpt.get();
            long available = "CREDIT".equals(card.getCardType())
                    ? (card.getCreditLimitMinor() == null ? 0L : card.getCreditLimitMinor())
                            - (card.getUsedCreditMinor() == null ? 0L : card.getUsedCreditMinor())
                    : (card.getBalanceMinor() == null ? 0L : card.getBalanceMinor());
            if (available < amountMinor) {
                decline(auth, "51", "CREDIT".equals(card.getCardType()) ? "可用额度不足" : "卡余额不足");
                return;
            }
        }
        if (ecom && (amountMinor >= threshold || orgs.isOverseas(org))) {
            auth.setResult(Enums.AuthResult.THREE_DS.name());
            auth.setThreeDs(1);
            auth.setResponseCode("00");
            auth.setResponseMsg(orgs.isOverseas(org) ? "境外行 ECOM 强制 3DS 认证" : "需完成 3DS 认证");
            return;
        }
        // 直接消费当场扣卡；预授权等到请款再扣，3DS 挑战等认证通过再扣
        if ("AUTH".equals(auth.getAuthType()) && cardOpt.isPresent()) {
            if (!cards.spend(cardOpt.get(), amountMinor)) {
                decline(auth, "51", "卡余额不足");
            }
        }
    }

    private void decline(CardAuth auth, String code, String msg) {
        auth.setResult(Enums.AuthResult.DECLINED.name());
        auth.setResponseCode(code);
        auth.setResponseMsg(msg);
    }

    /** 卡号掩码：前 6 后 4，中间打码。 */
    private String mask(String digits) {
        return digits.substring(0, 6) + "******" + digits.substring(digits.length() - 4);
    }

    private AuthVO toVO(CardAuth a) {
        return new AuthVO(a.getAuthNo(), a.getResult(), a.getResponseCode(), a.getResponseMsg(),
                a.getThreeDs() != null && a.getThreeDs() == 1, a.getCardNoMasked(),
                a.getOrgNo(), orgs.nameOf(a.getOrgNo()),
                a.getAuthType(), a.getAmountMinor() == null ? 0L : a.getAmountMinor(), a.getRelatedAuthNo(),
                a.getCapturedMinor() == null ? 0L : a.getCapturedMinor(),
                a.getLifecycle());
    }

    /** 组报文：消费/预授权 0100，请款 0200，撤销 0420，响应码按 +10 的报文类型给。 */
    private void attachIso(CardAuth auth) {
        boolean capture = "CAPTURE".equals(auth.getAuthType());
        String mti = capture ? "0200" : "0100";
        auth.setMti(mti);
        String related = capture ? auth.getRelatedAuthNo() : null;
        auth.setIsoRequest(IsoAuthMessages.request(mti, auth.getAuthNo(), auth.getCardNoMasked(),
                auth.getAmountMinor(), auth.getCurrency(), auth.getMerchantName(), auth.getMcc(),
                auth.getChannel(), "000000", related));
        auth.setIsoResponse(IsoAuthMessages.response(mti, auth.getAuthNo(), auth.getCardNoMasked(),
                auth.getAmountMinor(), auth.getCurrency(), auth.getMerchantName(), auth.getMcc(),
                auth.getChannel(), "000000", related, auth.getResponseCode()));
    }

    /** 撤销报文：0420 冲正，复用原授权卡号商户，DE90 指回原授权。 */
    private void attachVoidIso(CardAuth auth, String responseCode) {
        auth.setMti("0420");
        auth.setIsoRequest(IsoAuthMessages.request("0420", auth.getAuthNo(), auth.getCardNoMasked(),
                auth.getAmountMinor(), auth.getCurrency(), auth.getMerchantName(), auth.getMcc(),
                auth.getChannel(), "000000", auth.getAuthNo()));
        auth.setIsoResponse(IsoAuthMessages.response("0420", auth.getAuthNo(), auth.getCardNoMasked(),
                auth.getAmountMinor(), auth.getCurrency(), auth.getMerchantName(), auth.getMcc(),
                auth.getChannel(), "000000", auth.getAuthNo(), responseCode));
    }

    /**
     * 报文视图：原文用十六进制，fields 已按域号解析好，前端直接列表展示。
     *
     * @param authNo         授权流水号
     * @param mti            报文类型
     * @param request        请求原文
     * @param response       响应原文
     * @param requestFields  请求域
     * @param responseFields 响应域
     */
    public record IsoView(String authNo, String mti, String request, String response,
                          java.util.Map<Integer, String> requestFields,
                          java.util.Map<Integer, String> responseFields) {
    }
}