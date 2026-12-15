package com.chaibank.acquiring.service;

import com.chaibank.acquiring.dto.CardOpenDTO;
import com.chaibank.acquiring.entity.BankCard;
import com.chaibank.acquiring.entity.BankCardBin;
import com.chaibank.acquiring.entity.BankCardTxn;
import com.chaibank.acquiring.mapper.BankCardMapper;
import com.chaibank.acquiring.repository.BankCardBinRepository;
import com.chaibank.acquiring.repository.BankCardRepository;
import com.chaibank.acquiring.repository.BankCardTxnRepository;
import com.chaibank.common.BizException;
import com.chaibank.common.Enums;
import com.chaibank.common.IdGen;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.HexFormat;
import java.util.List;
import java.util.Optional;

/**
 * 卡片域：卡 BIN 登记、开卡、状态维护，以及授权环节要用的卡号定位。
 *
 * <p>卡号不落明文，库里只有 SHA-256 与掩码；开卡时生成符合 Luhn 校验的卡号，
 * 仅在开卡应答里回一次，之后任何查询都只见掩码。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class CardService {

    /** 借记卡默认余额（分）：开卡未指定时给 0。 */
    private static final SecureRandom RANDOM = new SecureRandom();

    private final BankCardRepository cards;
    private final BankCardBinRepository bins;
    private final BankCardMapper cardMapper;
    private final BankCardTxnRepository cardTxns;

    /** 卡段列表。 */
    public List<BankCardBin> listBins() {
        return bins.listAll();
    }

    /** 卡列表。 */
    public List<BankCard> list(String orgNo, String status, int limit) {
        return cards.listCards(orgNo, status, limit);
    }

    /** 按掩码取卡，不存在报错。 */
    public BankCard require(String cardNoMasked) {
        return cards.findByMasked(cardNoMasked)
                .orElseThrow(() -> new BizException("卡片不存在：" + cardNoMasked));
    }

    /** 按卡号明文定位卡片，卡号不合法或不存在返回空。 */
    public Optional<BankCard> locate(String digits) {
        if (digits == null || !digits.matches("\\d{13,19}")) {
            return Optional.empty();
        }
        return cards.findByHash(hash(digits));
    }

    /** 按掩码定位卡片。 */
    public Optional<BankCard> locateByMasked(String cardNoMasked) {
        if (cardNoMasked == null || cardNoMasked.isBlank()) {
            return Optional.empty();
        }
        return cards.findByMasked(cardNoMasked);
    }

    /**
     * 开卡：按 BIN 生成 Luhn 合法卡号，卡号明文只在应答里回一次。
     *
     * @param dto 开卡入参
     * @return 卡片（含一次性明文卡号）
     */
    @Transactional
    public CardOpenDTO.Opened open(CardOpenDTO dto) {
        BankCardBin bin = bins.findByBin(dto.bin())
                .orElseThrow(() -> new BizException("BIN 未登记：" + dto.bin()));
        if (!Enums.CardStatus.ACTIVE.name().equals(bin.getStatus())) {
            throw new BizException("BIN " + bin.getBin() + " 已停用，不能开卡");
        }
        String pan = generatePan(bin.getBin());
        String cardType = dto.cardType() == null || dto.cardType().isBlank() ? bin.getCardType() : dto.cardType();
        BankCard card = new BankCard();
        card.setCardNoHash(hash(pan));
        card.setCardNoMasked(mask(pan));
        card.setCardLast4(pan.substring(pan.length() - 4));
        card.setBin(bin.getBin());
        card.setOrgNo(bin.getOrgNo());
        card.setBrand(bin.getBrand());
        card.setCardType(cardType);
        card.setHolderName(dto.holderName());
        card.setHolderIdNo(dto.holderIdNo());
        card.setCurrency(dto.currency() == null || dto.currency().isBlank() ? "CNY" : dto.currency());
        card.setBalanceMinor(dto.balanceMinor() == null ? 0L : dto.balanceMinor());
        card.setCreditLimitMinor(dto.creditLimitMinor() == null ? 0L : dto.creditLimitMinor());
        card.setUsedCreditMinor(0L);
        card.setSingleLimitMinor(bin.getSingleLimitMinor());
        card.setThreeDsThresholdMinor(bin.getThreeDsThresholdMinor());
        LocalDate expiry = LocalDate.now().plusYears(5);
        card.setExpiryMonth(expiry.getMonthValue());
        card.setExpiryYear(expiry.getYear());
        card.setStatus(Enums.CardStatus.ACTIVE.name());
        card.setOpenedAt(LocalDateTime.now());
        card.setCreatedAt(LocalDateTime.now());
        card.setUpdatedAt(LocalDateTime.now());
        cards.save(card);
        log.info("开卡 {} BIN {} 法人 {} 类型 {}", card.getCardNoMasked(), card.getBin(), card.getOrgNo(), cardType);
        return new CardOpenDTO.Opened(card, pan);
    }

    /**
     * 改卡状态：ACTIVE 正常、FROZEN 冻结（挂失/风控）、CLOSED 销卡只进不出。
     *
     * @param cardNoMasked 卡号掩码
     * @param value        目标状态
     * @return 更新后的卡片
     */
    @Transactional
    public BankCard changeStatus(String cardNoMasked, String value) {
        String status = value == null ? "" : value.toUpperCase();
        if (!List.of(Enums.CardStatus.ACTIVE.name(), Enums.CardStatus.FROZEN.name(),
                Enums.CardStatus.CLOSED.name()).contains(status)) {
            throw new BizException("不支持的状态：" + value);
        }
        BankCard card = require(cardNoMasked);
        if (Enums.CardStatus.CLOSED.name().equals(card.getStatus())
                && !Enums.CardStatus.CLOSED.name().equals(status)) {
            throw new BizException("已销卡不能恢复：" + cardNoMasked);
        }
        card.setStatus(status);
        card.setUpdatedAt(LocalDateTime.now());
        cards.updateById(card);
        log.info("卡状态变更 {} -> {}", cardNoMasked, status);
        return card;
    }

    /**
     * 借记卡扣款；贷记卡占额度。成功返回 true。
     *
     * @param card   卡片
     * @param amount 金额（分）
     * @return 是否成功
     */
    public boolean spend(BankCard card, long amount) {
        boolean ok = "CREDIT".equals(card.getCardType())
                ? cardMapper.useCredit(card.getCardNoHash(), amount) > 0
                : cardMapper.debitBalance(card.getCardNoHash(), amount) > 0;
        if (ok) {
            log.info("卡片动账 {} {} {} 分", card.getCardNoMasked(), card.getCardType(), amount);
            BankCard fresh = cards.findByMasked(card.getCardNoMasked()).orElse(card);
            write(fresh, "AUTH", "DEBIT", amount, null, "卡授权扣款");
        }
        return ok;
    }

    /** 退回卡片资金（撤销、退货、拒付）。 */
    public void refund(BankCard card, long amount) {
        if (amount <= 0) {
            return;
        }
        if ("CREDIT".equals(card.getCardType())) {
            cards.update(null, com.baomidou.mybatisplus.core.toolkit.Wrappers.<BankCard>lambdaUpdate()
                    .setSql("used_credit_minor = greatest(used_credit_minor - " + amount + ", 0)")
                    .eq(BankCard::getCardNoHash, card.getCardNoHash()));
        } else {
            cardMapper.creditBalance(card.getCardNoHash(), amount);
        }
        BankCard fresh = cards.findByMasked(card.getCardNoMasked()).orElse(card);
        write(fresh, "REFUND", "CREDIT", amount, null, "卡退款入账");
    }

    /**
     * 给卡入金（柜面/转账充值）。
     *
     * @param cardNoMasked 卡号掩码
     * @param amountMinor  金额（分）
     * @param refNo        关联单号
     * @return 入金后卡片
     */
    @Transactional
    public BankCard topup(String cardNoMasked, long amountMinor, String refNo) {
        if (amountMinor <= 0) {
            throw new BizException("入金金额必须大于 0");
        }
        BankCard card = require(cardNoMasked);
        if (!Enums.CardStatus.ACTIVE.name().equals(card.getStatus())) {
            throw new BizException("卡片状态不可入金：" + card.getStatus());
        }
        cardMapper.creditBalance(card.getCardNoHash(), amountMinor);
        BankCard fresh = require(cardNoMasked);
        write(fresh, "TOPUP", "CREDIT", amountMinor, refNo, "卡入金");
        log.info("卡入金 {} {} 分", cardNoMasked, amountMinor);
        return fresh;
    }

    /** 某张卡的流水。 */
    public List<BankCardTxn> txns(String cardNoMasked, int limit) {
        require(cardNoMasked);
        return cardTxns.listByCard(cardNoMasked, limit);
    }

    /** 记一行卡流水。 */
    private void write(BankCard card, String bizType, String direction, long amount, String refNo, String remark) {
        BankCardTxn t = new BankCardTxn();
        t.setTxnNo(IdGen.next("CTX"));
        t.setCardNoMasked(card.getCardNoMasked());
        t.setBizType(bizType);
        t.setDirection(direction);
        t.setAmountMinor(amount);
        t.setBalanceAfterMinor(card.getBalanceMinor() == null ? 0L : card.getBalanceMinor());
        t.setCurrency(card.getCurrency());
        t.setRefNo(refNo);
        t.setRemark(remark);
        t.setCreatedAt(LocalDateTime.now());
        cardTxns.save(t);
    }

    /** 判断卡是否过期。 */
    public boolean expired(BankCard card) {
        LocalDate end = LocalDate.of(card.getExpiryYear(), card.getExpiryMonth(), 1)
                .plusMonths(1).minusDays(1);
        return end.isBefore(LocalDate.now());
    }

    /** 卡号 SHA-256。 */
    public static String hash(String pan) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            return HexFormat.of().formatHex(md.digest(pan.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new BizException("卡号摘要计算失败：" + e.getMessage());
        }
    }

    /** 卡号掩码：前 6 后 4。 */
    public static String mask(String pan) {
        return pan.substring(0, 6) + "******" + pan.substring(pan.length() - 4);
    }

    /** 按 BIN 生成 16 位 Luhn 合法卡号。 */
    private String generatePan(String bin) {
        String body = bin;
        while (body.length() < 15) {
            body += RANDOM.nextInt(10);
        }
        return body + luhnDigit(body);
    }

    /** 计算 Luhn 校验位。 */
    private int luhnDigit(String body) {
        int sum = 0;
        boolean doubleIt = true;
        for (int i = body.length() - 1; i >= 0; i--) {
            int d = body.charAt(i) - '0';
            if (doubleIt) {
                d *= 2;
                if (d > 9) {
                    d -= 9;
                }
            }
            sum += d;
            doubleIt = !doubleIt;
        }
        return (10 - sum % 10) % 10;
    }
}