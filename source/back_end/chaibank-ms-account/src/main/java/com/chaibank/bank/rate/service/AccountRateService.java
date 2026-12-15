package com.chaibank.rate.service;

import com.chaibank.account.entity.BankAccount;
import com.chaibank.account.repository.BankAccountRepository;
import com.chaibank.common.BizException;
import com.chaibank.common.Enums;
import com.chaibank.common.IdGen;
import com.chaibank.interest.entity.BankDemandRate;
import com.chaibank.interest.repository.BankDemandRateRepository;
import com.chaibank.rate.dto.RateAgreementDTO;
import com.chaibank.rate.dto.RateProductDTO;
import com.chaibank.rate.entity.BankAccountRate;
import com.chaibank.rate.entity.BankRateProduct;
import com.chaibank.rate.repository.BankAccountRateRepository;
import com.chaibank.rate.repository.BankRateProductRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * 账户利率：档位是价格表，协议是账户挂价，计息先看协议再回挂牌。
 *
 * <p>同一个账户同一时间只允许一份生效协议，新签约会把上一份的失效日截到新协议生效日前一天，
 * 保证按日期回看时区间不重叠、不出现两份同时生效。</p>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class AccountRateService {

    private final BankRateProductRepository products;
    private final BankAccountRateRepository agreements;
    private final BankAccountRepository accounts;
    private final BankDemandRateRepository listed;

    /** 档位列表，带每个档位挂了多少份生效协议。 */
    public Map<String, Object> listProducts() {
        List<BankRateProduct> all = products.listAll();
        Map<String, Integer> used = new HashMap<>();
        for (BankAccountRate a : agreements.listAll()) {
            if (Enums.RateStatus.ACTIVE.name().equals(a.getStatus())) {
                used.merge(a.getProductCode(), 1, Integer::sum);
            }
        }
        List<Map<String, Object>> rows = new ArrayList<>();
        for (BankRateProduct p : all) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("productCode", p.getProductCode());
            m.put("productName", p.getProductName());
            m.put("accountType", p.getAccountType());
            m.put("currency", p.getCurrency());
            m.put("annualRate", p.getAnnualRate());
            m.put("minBalanceMinor", p.getMinBalanceMinor());
            m.put("status", p.getStatus());
            m.put("operator", p.getOperator());
            m.put("remark", p.getRemark());
            m.put("usedCount", used.getOrDefault(p.getProductCode(), 0));
            rows.add(m);
        }
        Map<String, Object> r = new HashMap<>();
        r.put("records", rows);
        r.put("activeCount", rows.stream().filter(m -> Enums.RateStatus.ACTIVE.name().equals(m.get("status"))).count());
        return r;
    }

    /** 新建档位。 */
    @Transactional
    public BankRateProduct createProduct(RateProductDTO dto) {
        if (products.byCode(dto.productCode()) != null) {
            throw new BizException("档位代码已存在：" + dto.productCode());
        }
        BankRateProduct p = new BankRateProduct();
        p.setProductCode(dto.productCode());
        p.setProductName(dto.productName());
        p.setAccountType(blankToNull(dto.accountType()));
        p.setCurrency(blankToNull(dto.currency()));
        p.setAnnualRate(dto.annualRate());
        p.setMinBalanceMinor(dto.minBalanceMinor() == null ? 0L : dto.minBalanceMinor());
        p.setStatus(Enums.RateStatus.ACTIVE.name());
        p.setOperator(dto.operator());
        p.setRemark(dto.remark());
        p.setCreatedAt(LocalDateTime.now());
        products.save(p);
        log.info("利率档位新建 {} {} {}%", p.getProductCode(), p.getProductName(), p.getAnnualRate());
        return p;
    }

    /** 改档位：代码不动，价格与适用范围可改。 */
    @Transactional
    public BankRateProduct updateProduct(String productCode, RateProductDTO dto) {
        BankRateProduct p = requireProduct(productCode);
        p.setProductName(dto.productName());
        p.setAccountType(blankToNull(dto.accountType()));
        p.setCurrency(blankToNull(dto.currency()));
        p.setAnnualRate(dto.annualRate());
        if (dto.minBalanceMinor() != null) {
            p.setMinBalanceMinor(dto.minBalanceMinor());
        }
        if (dto.operator() != null) {
            p.setOperator(dto.operator());
        }
        p.setRemark(dto.remark());
        p.setUpdatedAt(LocalDateTime.now());
        products.updateById(p);
        return p;
    }

    /** 停用或启用档位，停用前要求没有账户还挂着它。 */
    @Transactional
    public BankRateProduct toggleProduct(String productCode, String status) {
        BankRateProduct p = requireProduct(productCode);
        String target = Enums.RateStatus.ACTIVE.name().equalsIgnoreCase(status)
                ? Enums.RateStatus.ACTIVE.name() : Enums.RateStatus.CLOSED.name();
        if (Enums.RateStatus.CLOSED.name().equals(target)) {
            long inUse = agreements.listAll().stream()
                    .filter(a -> productCode.equals(a.getProductCode()))
                    .filter(a -> Enums.RateStatus.ACTIVE.name().equals(a.getStatus()))
                    .count();
            if (inUse > 0) {
                throw new BizException("还有 " + inUse + " 份协议挂着该档位，先解约再停用");
            }
        }
        p.setStatus(target);
        p.setUpdatedAt(LocalDateTime.now());
        products.updateById(p);
        return p;
    }

    /** 协议列表，可按账户过滤。 */
    public List<BankAccountRate> listAgreements(String accountNo) {
        if (accountNo == null || accountNo.isBlank()) {
            return agreements.listAll();
        }
        return agreements.listByAccount(accountNo);
    }

    /** 签约：写一份新协议并截断旧协议。 */
    @Transactional
    public BankAccountRate sign(RateAgreementDTO dto) {
        BankAccount account = accounts.findByAccountNo(dto.accountNo())
                .orElseThrow(() -> new BizException("账户不存在：" + dto.accountNo()));
        if (Enums.AccountStatus.CLOSED.name().equals(account.getStatus())) {
            throw new BizException("账户已销户，不能签约：" + dto.accountNo());
        }
        BankRateProduct product = requireProduct(dto.productCode());
        if (!Enums.RateStatus.ACTIVE.name().equals(product.getStatus())) {
            throw new BizException("档位已停用：" + dto.productCode());
        }
        if (product.getAccountType() != null && !product.getAccountType().equals(account.getAccountType())) {
            throw new BizException("档位仅适用 " + product.getAccountType() + "，本户是 " + account.getAccountType());
        }
        if (product.getCurrency() != null && !product.getCurrency().equals(account.getCurrency())) {
            throw new BizException("档位仅适用 " + product.getCurrency() + "，本户是 " + account.getCurrency());
        }
        LocalDate from = dto.effectiveFrom() == null ? LocalDate.now() : dto.effectiveFrom();
        if (from.isBefore(LocalDate.now().minusYears(1))) {
            throw new BizException("生效日不能早于一年前：" + from);
        }
        BigDecimal rate = dto.annualRate() == null ? product.getAnnualRate() : dto.annualRate();
        checkRate(rate);

        // 上一份协议保留区间，只把失效日截到新协议生效日前一天，历史按日期回看仍拿得到当时的价
        Optional<BankAccountRate> prev = agreements.latest(dto.accountNo());
        if (prev.isPresent()) {
            BankAccountRate old = prev.get();
            if (!from.isAfter(old.getEffectiveFrom())) {
                throw new BizException("新协议生效日必须晚于在执行的协议（" + old.getEffectiveFrom()
                        + "），要换价请先终止旧协议");
            }
            old.setEffectiveTo(from.minusDays(1));
            old.setUpdatedAt(LocalDateTime.now());
            agreements.updateById(old);
        }

        BankAccountRate row = new BankAccountRate();
        row.setAgreementNo(IdGen.next("ARA"));
        row.setAccountNo(dto.accountNo());
        row.setProductCode(dto.productCode());
        row.setAnnualRate(rate);
        row.setEffectiveFrom(from);
        row.setStatus(Enums.RateStatus.ACTIVE.name());
        row.setOperator(dto.operator());
        row.setRemark(dto.remark());
        row.setCreatedAt(LocalDateTime.now());
        agreements.save(row);
        log.info("账户利率签约 {} 档位 {} 利率 {}% 生效 {}", row.getAgreementNo(), dto.productCode(), rate, from);
        return row;
    }

    /** 终止协议：当天失效，计息回到挂牌。 */
    @Transactional
    public BankAccountRate terminate(String agreementNo, String operator, String reason) {
        BankAccountRate row = agreements.byNo(agreementNo);
        if (row == null) {
            throw new BizException("协议不存在：" + agreementNo);
        }
        if (!Enums.RateStatus.ACTIVE.name().equals(row.getStatus())) {
            throw new BizException("协议已终止：" + agreementNo);
        }
        row.setStatus(Enums.RateStatus.CLOSED.name());
        row.setEffectiveTo(row.getEffectiveTo() == null ? LocalDate.now() : row.getEffectiveTo());
        row.setOperator(operator == null ? row.getOperator() : operator);
        row.setRemark(reason);
        row.setUpdatedAt(LocalDateTime.now());
        agreements.updateById(row);
        log.info("账户利率解约 {} 原因 {}", agreementNo, reason);
        return row;
    }

    /**
     * 账户在指定日期的执行利率：协议优先，没有协议回币种挂牌。
     *
     * @param accountNo 账号
     * @param date      计价日，空为今天
     * @return {annualRate, source, productCode, agreementNo}，无任何价格时返回空
     */
    public Map<String, Object> effectiveRate(String accountNo, LocalDate date) {
        BankAccount account = accounts.findByAccountNo(accountNo)
                .orElseThrow(() -> new BizException("账户不存在：" + accountNo));
        LocalDate day = date == null ? LocalDate.now() : date;
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("accountNo", accountNo);
        m.put("currency", account.getCurrency());
        m.put("date", day.toString());
        Optional<BankAccountRate> agree = agreements.effective(accountNo, day);
        if (agree.isPresent()) {
            m.put("annualRate", agree.get().getAnnualRate());
            m.put("source", Enums.RateSource.AGREEMENT.name());
            m.put("sourceLabel", Enums.RateSource.AGREEMENT.label());
            m.put("productCode", agree.get().getProductCode());
            m.put("agreementNo", agree.get().getAgreementNo());
            return m;
        }
        Optional<BankDemandRate> rate = listed.effective(account.getCurrency(), day);
        m.put("annualRate", rate.map(BankDemandRate::getAnnualRate).orElse(null));
        m.put("source", rate.isPresent() ? Enums.RateSource.LISTED.name() : null);
        m.put("sourceLabel", rate.isPresent() ? Enums.RateSource.LISTED.label() : null);
        m.put("productCode", null);
        m.put("agreementNo", null);
        return m;
    }

    /** 概览：档位数、生效协议数、覆盖账户数、协议平均利率。 */
    public Map<String, Object> overview() {
        List<BankAccountRate> all = agreements.listAll();
        long active = all.stream().filter(a -> Enums.RateStatus.ACTIVE.name().equals(a.getStatus())).count();
        BigDecimal sum = BigDecimal.ZERO;
        int n = 0;
        for (BankAccountRate a : all) {
            if (Enums.RateStatus.ACTIVE.name().equals(a.getStatus())) {
                sum = sum.add(a.getAnnualRate());
                n++;
            }
        }
        Map<String, Object> r = new LinkedHashMap<>();
        r.put("productCount", products.listAll().size());
        r.put("activeProductCount", products.listActive().size());
        r.put("agreementCount", all.size());
        r.put("activeAgreementCount", active);
        r.put("avgAgreementRate", n == 0 ? null
                : sum.divide(BigDecimal.valueOf(n), 4, java.math.RoundingMode.HALF_UP));
        r.put("listedRates", listed.listActive());
        return r;
    }

    /** 取档位，没有就报错。 */
    private BankRateProduct requireProduct(String productCode) {
        BankRateProduct p = products.byCode(productCode);
        if (p == null) {
            throw new BizException("档位不存在：" + productCode);
        }
        return p;
    }

    /** 利率上下限。 */
    private void checkRate(BigDecimal rate) {
        if (rate == null) {
            throw new BizException("请填写年化利率");
        }
        if (rate.signum() < 0) {
            throw new BizException("年化利率不能为负：" + rate);
        }
        if (rate.compareTo(new BigDecimal("20")) > 0) {
            throw new BizException("年化利率不能高于 20%：" + rate);
        }
    }

    private String blankToNull(String v) {
        return v == null || v.isBlank() ? null : v;
    }
}