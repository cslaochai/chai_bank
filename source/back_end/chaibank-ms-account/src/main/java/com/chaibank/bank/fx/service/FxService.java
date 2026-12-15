package com.chaibank.fx.service;

import com.chaibank.account.entity.BankAccount;
import com.chaibank.account.entity.BankTxn;
import com.chaibank.account.mapper.BankAccountMapper;
import com.chaibank.account.repository.BankTxnRepository;
import com.chaibank.account.service.BankAccountService;
import com.chaibank.common.BizException;
import com.chaibank.common.Enums;
import com.chaibank.common.IdGen;
import com.chaibank.fx.dto.FxDealDTO;
import com.chaibank.fx.entity.BankFxDeal;
import com.chaibank.fx.entity.BankFxRate;
import com.chaibank.fx.repository.BankFxDealRepository;
import com.chaibank.fx.repository.BankFxRateRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

/**
 * 结售汇：客户与银行之间换汇，外币腿与人民币腿同一事务落账。
 *
 * <p>结汇客户卖出外币，按买入价折算，手续费从到手人民币里扣；
 * 购汇客户买入外币，按卖出价折算，手续费加到付出人民币上。
 * 每笔成交只动两个账户各一次，余额与流水始终对得上。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class FxService {

    /** 万分之一的口径基准，牌价点差与手续费都按它换算。 */
    private static final long BPS_BASE = 10_000L;
    /** 人民币币种码。 */
    private static final String CNY = "CNY";

    private final BankAccountService accountService;
    private final BankAccountMapper accountMapper;
    private final BankTxnRepository txns;
    private final BankFxRateRepository rates;
    private final BankFxDealRepository deals;

    @Value("${chaibank.fx.default-pair:USD/CNY}")
    private String defaultPair;
    @Value("${chaibank.fx.fee-bps:10}")
    private long feeBps;
    @Value("${chaibank.fx.min-fx-minor:100}")
    private long minFxMinor;
    @Value("${chaibank.fx.max-fx-minor:500000000}")
    private long maxFxMinor;
    @Value("${chaibank.fx.default-cny-account:6217000000000001}")
    private String defaultCnyAccount;
    @Value("${chaibank.fx.default-fx-account:6217000000000002}")
    private String defaultFxAccount;
    @Value("${chaibank.fx.spread-bps:15}")
    private long spreadBps;

    /** 牌价牌面：各币对最新一条。 */
    public List<BankFxRate> rates() {
        return rates.latestOfEachPair();
    }

    /** 某币对的历史牌价。 */
    public List<BankFxRate> history(String pairCode, int limit) {
        String pair = pairCode == null || pairCode.isBlank() ? defaultPair : pairCode;
        return rates.history(pair, limit);
    }

    /** 成交列表。 */
    public List<BankFxDeal> list(String dealType, int limit) {
        return deals.list(dealType, limit);
    }

    /** 当日成交汇总。 */
    public Map<String, Object> summary() {
        return deals.summaryOfDay(LocalDate.now());
    }

    /** 配置口径，前端用来做默认值与阈值提示。 */
    public Map<String, Object> config() {
        return Map.of(
                "defaultPair", defaultPair,
                "feeBps", feeBps,
                "minFxMinor", minFxMinor,
                "maxFxMinor", maxFxMinor,
                "spreadBps", spreadBps,
                "defaultCnyAccount", defaultCnyAccount,
                "defaultFxAccount", defaultFxAccount);
    }

    /**
     * 结汇 / 购汇下单。
     *
     * @param dto 入参
     * @return 成交记录
     */
    @Transactional
    public BankFxDeal deal(FxDealDTO dto) {
        Enums.FxDealType type = Enums.FxDealType.of(dto.dealType());
        String pairCode = dto.pairCode() == null || dto.pairCode().isBlank() ? defaultPair : dto.pairCode().trim();
        long fxAmount = dto.fxAmountMinor();
        if (fxAmount < minFxMinor) {
            throw new BizException("低于最小起做金额：" + minFxMinor + " 分");
        }
        if (fxAmount > maxFxMinor) {
            throw new BizException("超过单笔上限：" + maxFxMinor + " 分");
        }

        BankFxRate rate = rates.latest(pairCode);
        if (rate == null) {
            throw new BizException("暂无该币对牌价：" + pairCode);
        }
        String fxAccountNo = dto.fxAccountNo() == null || dto.fxAccountNo().isBlank()
                ? defaultFxAccount : dto.fxAccountNo().trim();
        String cnyAccountNo = dto.cnyAccountNo() == null || dto.cnyAccountNo().isBlank()
                ? defaultCnyAccount : dto.cnyAccountNo().trim();
        if (fxAccountNo.equals(cnyAccountNo)) {
            throw new BizException("外币户与人民币户不能是同一个账户");
        }

        BankAccount fxAccount = accountService.require(fxAccountNo);
        BankAccount cnyAccount = accountService.require(cnyAccountNo);
        if (!rate.getBaseCcy().equals(fxAccount.getCurrency())) {
            throw new BizException("外币户币种与币对不符：账户 " + fxAccount.getCurrency()
                    + "，币对 " + rate.getBaseCcy());
        }
        if (!CNY.equals(cnyAccount.getCurrency())) {
            throw new BizException("人民币户币种不是 CNY：" + cnyAccountNo);
        }
        if (Enums.AccountStatus.CLOSED.name().equals(fxAccount.getStatus())
                || Enums.AccountStatus.FROZEN.name().equals(fxAccount.getStatus())) {
            throw new BizException("外币户当前不可动账：" + fxAccountNo);
        }

        BigDecimal price = type == Enums.FxDealType.SETTLE ? rate.getSpotBuy() : rate.getSpotSell();
        long cnyAmount = BigDecimal.valueOf(fxAmount)
                .multiply(price)
                .setScale(0, RoundingMode.HALF_UP)
                .longValueExact();
        long fee = BigDecimal.valueOf(cnyAmount)
                .multiply(BigDecimal.valueOf(feeBps))
                .divide(BigDecimal.valueOf(BPS_BASE), 0, RoundingMode.HALF_UP)
                .longValueExact();
        long settle = type == Enums.FxDealType.SETTLE ? cnyAmount - fee : cnyAmount + fee;

        String bizType = type == Enums.FxDealType.SETTLE
                ? Enums.BizType.FX_SETTLE.name() : Enums.BizType.FX_PURCHASE.name();
        String remark = dto.remark() == null || dto.remark().isBlank()
                ? type.label() + " " + pairCode + "，折算 " + money(cnyAmount) + " 元，手续费 " + money(fee) + " 元"
                : dto.remark();

        if (type == Enums.FxDealType.SETTLE) {
            // 客户卖出外币、买入人民币：外币户出、人民币户进（到手扣手续费）
            withdraw(fxAccount, fxAmount, bizType, "结汇卖出 " + rate.getBaseCcy(), remark);
            deposit(cnyAccount, settle, bizType, "结汇所得人民币", remark);
        } else {
            // 客户买入外币：人民币户出（含手续费）、外币户进
            withdraw(cnyAccount, settle, bizType, "购汇付出人民币", remark);
            deposit(fxAccount, fxAmount, bizType, "购汇买入 " + rate.getBaseCcy(), remark);
        }

        BankFxDeal deal = new BankFxDeal();
        deal.setDealNo(IdGen.next("FX"));
        deal.setDealType(type.name());
        deal.setPairCode(pairCode);
        deal.setFxAccountNo(fxAccountNo);
        deal.setCnyAccountNo(cnyAccountNo);
        deal.setFxAmountMinor(fxAmount);
        deal.setRate(price);
        deal.setCnyAmountMinor(cnyAmount);
        deal.setFeeMinor(fee);
        deal.setSettleMinor(settle);
        deal.setOperator(dto.operator());
        deal.setStatus(Enums.FxDealStatus.DONE.name());
        deal.setRemark(remark);
        deal.setCreatedAt(LocalDateTime.now());
        deals.save(deal);
        log.info("{} 成交 {} {} 分，价 {}，人民币 {} 分，手续费 {} 分",
                type.label(), deal.getDealNo(), fxAmount, price, cnyAmount, fee);
        return deal;
    }

    /** 可用余额充足才扣，不足直接报错。 */
    private void withdraw(BankAccount account, long amount, String bizType, String counterparty, String remark) {
        int ok = accountMapper.debitIfEnough(account.getAccountNo(), amount);
        if (ok == 0) {
            BankAccount now = accountService.require(account.getAccountNo());
            throw new BizException("可用余额不足：" + account.getAccountNo()
                    + "，可用 " + money(now.getAvailableMinor()) + " 元");
        }
        writeTxn(account.getAccountNo(), Enums.Direction.DEBIT, amount, bizType, counterparty, remark);
    }

    /** 入账，冻结户也能进（只收不付）。 */
    private void deposit(BankAccount account, long amount, String bizType, String counterparty, String remark) {
        accountMapper.addBalance(account.getAccountNo(), amount);
        writeTxn(account.getAccountNo(), Enums.Direction.CREDIT, amount, bizType, counterparty, remark);
    }

    /** 落一笔流水，余额取动账后的实际值。 */
    private void writeTxn(String accountNo, Enums.Direction direction, long amount,
                          String bizType, String counterparty, String remark) {
        BankAccount after = accountService.require(accountNo);
        BankTxn txn = new BankTxn();
        txn.setTxnNo(IdGen.next("BTX"));
        txn.setAccountNo(accountNo);
        txn.setDirection(direction.name());
        txn.setAmountMinor(amount);
        txn.setBalanceAfterMinor(after.getBalanceMinor());
        txn.setCurrency(after.getCurrency());
        txn.setBizType(bizType);
        txn.setCounterpartyName(counterparty);
        txn.setRefNo(null);
        txn.setRemark(remark);
        txn.setOccurredAt(LocalDateTime.now());
        txn.setCreatedAt(LocalDateTime.now());
        txns.save(txn);
    }

    /** 分转元展示。 */
    private static String money(long minor) {
        return BigDecimal.valueOf(minor).movePointLeft(2).setScale(2, RoundingMode.HALF_UP).toPlainString();
    }
}