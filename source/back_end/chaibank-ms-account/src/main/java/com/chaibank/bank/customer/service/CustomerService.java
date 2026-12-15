package com.chaibank.customer.service;

import com.chaibank.common.BizException;
import com.chaibank.common.Enums;
import com.chaibank.common.IdGen;
import com.chaibank.customer.dto.CustomerDTO;
import com.chaibank.customer.entity.BankCustomer;
import com.chaibank.customer.repository.BankCustomerRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** 客户主档：建档、维护、状态变更与一户视图。 */
@Service
@Slf4j
@RequiredArgsConstructor
public class CustomerService {

    /** 尽调到期预警天数。 */
    private static final int KYC_WARN_DAYS = 60;

    private final BankCustomerRepository customers;
    private final JdbcTemplate jdbc;

    /** 默认归属法人。 */
    @Value("${chaibank.customer.default-org:CHB-CN}")
    private String defaultOrg;

    /** 默认国别。 */
    @Value("${chaibank.customer.default-country:CN}")
    private String defaultCountry;

    /** 尽调有效期（年），建档未填时按此顺延。 */
    @Value("${chaibank.customer.kyc-years:2}")
    private int kycYears;

    /** 未传经办人时的默认值，避免审计字段为空。 */
    @Value("${chaibank.customer.default-operator:system}")
    private String defaultOperator;

    /**
     * 客户列表。
     *
     * @param keyword 名称 / 客户号 / 证件号
     * @param type    客户类型
     * @param status  状态
     * @return 客户
     */
    public List<BankCustomer> list(String keyword, String type, String status) {
        return customers.list(keyword, type, status);
    }

    /**
     * 建档。
     *
     * @param dto 入参
     * @return 客户
     */
    @Transactional
    public BankCustomer create(CustomerDTO dto) {
        if (!StringUtils.hasText(dto.customerName())) {
            throw new BizException("客户名称不能为空");
        }
        Enums.CustomerType type = parseEnum(Enums.CustomerType.class, dto.customerType(),
                Enums.CustomerType.ENTERPRISE, "客户类型");
        Enums.CertType certType = parseEnum(Enums.CertType.class, dto.certType(),
                Enums.CertType.USCC, "证件类型");
        if (!StringUtils.hasText(dto.certNo())) {
            throw new BizException("证件号码不能为空");
        }
        String certNo = dto.certNo().trim();
        if (Enums.CertType.USCC == certType && certNo.length() != 18) {
            throw new BizException("统一社会信用代码应为 18 位：" + certNo);
        }
        if (customers.findByCert(certType.name(), certNo) != null) {
            throw new BizException("该证件号已存在客户档案：" + certNo);
        }

        Enums.RiskLevel risk = parseEnum(Enums.RiskLevel.class, dto.riskLevel(),
                Enums.RiskLevel.LOW, "风险等级");
        Enums.KycStatus kyc = parseEnum(Enums.KycStatus.class, dto.kycStatus(),
                Enums.KycStatus.PENDING, "KYC 状态");

        BankCustomer c = new BankCustomer();
        c.setCustomerNo(StringUtils.hasText(dto.customerNo()) ? dto.customerNo().trim() : IdGen.next("CIF"));
        if (customers.findByNo(c.getCustomerNo()) != null) {
            throw new BizException("客户号已占用：" + c.getCustomerNo());
        }
        c.setCustomerName(dto.customerName().trim());
        c.setShortName(dto.shortName());
        c.setCustomerType(type.name());
        c.setCertType(certType.name());
        c.setCertNo(certNo);
        c.setCountry(StringUtils.hasText(dto.country()) ? dto.country().trim() : defaultCountry);
        c.setIndustry(dto.industry());
        c.setLegalPerson(dto.legalPerson());
        c.setContactName(dto.contactName());
        c.setContactPhone(dto.contactPhone());
        c.setAddress(dto.address());
        c.setRiskLevel(risk.name());
        c.setKycStatus(kyc.name());
        c.setKycExpireDate(parseDate(dto.kycExpireDate(), LocalDate.now().plusYears(kycYears)));
        c.setOrgNo(StringUtils.hasText(dto.orgNo()) ? dto.orgNo().trim() : defaultOrg);
        c.setStatus(Enums.CustomerStatus.ACTIVE.name());
        c.setOperator(StringUtils.hasText(dto.operator()) ? dto.operator().trim() : defaultOperator);
        c.setRemark(dto.remark());
        c.setCreatedAt(LocalDateTime.now());
        c.setUpdatedAt(LocalDateTime.now());
        customers.save(c);
        log.info("客户建档 {} {} 类型 {} 证件 {}", c.getCustomerNo(), c.getCustomerName(),
                c.getCustomerType(), c.getCertNo());
        return c;
    }

    /**
     * 维护：只允许改名称、联系人、行业、风险等级、KYC 与备注，证件与客户号不动。
     *
     * @param customerNo 客户号
     * @param dto        入参
     * @return 客户
     */
    @Transactional
    public BankCustomer update(String customerNo, CustomerDTO dto) {
        BankCustomer c = require(customerNo);
        if (Enums.CustomerStatus.CLOSED.name().equals(c.getStatus())) {
            throw new BizException("已销户客户不能再维护：" + customerNo);
        }
        if (StringUtils.hasText(dto.customerName())) {
            c.setCustomerName(dto.customerName().trim());
        }
        if (dto.shortName() != null) {
            c.setShortName(dto.shortName());
        }
        if (dto.industry() != null) {
            c.setIndustry(dto.industry());
        }
        if (dto.legalPerson() != null) {
            c.setLegalPerson(dto.legalPerson());
        }
        if (dto.contactName() != null) {
            c.setContactName(dto.contactName());
        }
        if (dto.contactPhone() != null) {
            c.setContactPhone(dto.contactPhone());
        }
        if (dto.address() != null) {
            c.setAddress(dto.address());
        }
        if (StringUtils.hasText(dto.riskLevel())) {
            c.setRiskLevel(parseEnum(Enums.RiskLevel.class, dto.riskLevel(),
                    Enums.RiskLevel.LOW, "风险等级").name());
        }
        if (StringUtils.hasText(dto.kycStatus())) {
            c.setKycStatus(parseEnum(Enums.KycStatus.class, dto.kycStatus(),
                    Enums.KycStatus.PENDING, "KYC 状态").name());
        }
        if (StringUtils.hasText(dto.kycExpireDate())) {
            c.setKycExpireDate(parseDate(dto.kycExpireDate(), null));
        }
        if (dto.remark() != null) {
            c.setRemark(dto.remark());
        }
        c.setUpdatedAt(LocalDateTime.now());
        customers.save(c);
        return c;
    }

    /**
     * 状态变更：冻结、恢复、销户；销户前要求名下无余额、无未结借据。
     *
     * @param customerNo 客户号
     * @param status     目标状态
     * @return 客户
     */
    @Transactional
    public BankCustomer changeStatus(String customerNo, String status) {
        BankCustomer c = require(customerNo);
        Enums.CustomerStatus target;
        try {
            target = Enums.CustomerStatus.valueOf(status);
        } catch (IllegalArgumentException e) {
            throw new BizException("未知的客户状态：" + status);
        }
        if (Enums.CustomerStatus.CLOSED == target) {
            long balance = count("select coalesce(sum(balance_minor), 0) from bank_account where owner_ref = ?",
                    customerNo);
            if (balance > 0) {
                throw new BizException("客户名下账户仍有余额，不能销户");
            }
            long openLoans = count("select count(*) from bank_loan l join bank_credit c on l.credit_no = c.credit_no "
                    + "where c.customer_no = ? and l.status <> ?", customerNo, Enums.LoanStatus.REPAID.name());
            if (openLoans > 0) {
                throw new BizException("客户名下仍有未结清借据，不能销户");
            }
        }
        c.setStatus(target.name());
        c.setUpdatedAt(LocalDateTime.now());
        customers.save(c);
        return c;
    }

    /**
     * 一户视图：客户本体、名下账户余额合计、授信与在贷、定期与结售汇笔数、KYC 剩余天数。
     *
     * @param customerNo 客户号
     * @return 视图
     */
    public Map<String, Object> detail(String customerNo) {
        BankCustomer c = require(customerNo);
        Map<String, Object> r = new LinkedHashMap<>();
        r.put("customer", c);

        List<Map<String, Object>> accounts = jdbc.queryForList(
                "select account_no, account_name, currency, balance_minor, available_minor, status "
                        + "from bank_account where owner_ref = ? order by account_no", customerNo);
        r.put("accounts", accounts);

        long balanceSum = 0;
        for (Map<String, Object> a : accounts) {
            Object v = a.get("balance_minor");
            if (v instanceof Number n) {
                balanceSum += n.longValue();
            }
        }
        r.put("balanceSumMinor", balanceSum);

        List<Map<String, Object>> credits = jdbc.queryForList(
                "select credit_no, total_minor, used_minor, annual_rate, expire_date, status "
                        + "from bank_credit where customer_no = ? order by created_at desc", customerNo);
        r.put("credits", credits);

        long creditTotal = 0;
        long creditUsed = 0;
        for (Map<String, Object> m : credits) {
            creditTotal += toLong(m.get("total_minor"));
            creditUsed += toLong(m.get("used_minor"));
        }
        r.put("creditTotalMinor", creditTotal);
        r.put("creditUsedMinor", creditUsed);

        long outstanding = 0;
        for (Map<String, Object> m : credits) {
            outstanding += count("select coalesce(sum(amount_minor - repaid_minor), 0) from bank_loan "
                    + "where credit_no = ? and status <> ?", m.get("credit_no"), Enums.LoanStatus.REPAID.name());
        }
        r.put("outstandingMinor", outstanding);

        r.put("depositCount", count("select count(*) from bank_time_deposit d "
                + "join bank_account a on d.account_no = a.account_no "
                + "where a.customer_no = ? and d.status = ?", customerNo, Enums.TimeDepositStatus.ACTIVE.name()));

        Long warn = null;
        if (c.getKycExpireDate() != null) {
            warn = ChronoUnit.DAYS.between(LocalDate.now(), c.getKycExpireDate());
        }
        r.put("kycDaysLeft", warn);
        r.put("kycExpired", warn != null && warn < 0);
        r.put("kycWarn", warn != null && warn >= 0 && warn <= KYC_WARN_DAYS);

        List<Map<String, Object>> timeline = new ArrayList<>();
        for (Map<String, Object> a : accounts) {
            Map<String, Object> t = new LinkedHashMap<>();
            t.put("type", "账户");
            t.put("ref", a.get("account_no"));
            t.put("desc", a.get("account_name"));
            t.put("amountMinor", a.get("balance_minor"));
            timeline.add(t);
        }
        for (Map<String, Object> m : credits) {
            Map<String, Object> t = new LinkedHashMap<>();
            t.put("type", "授信");
            t.put("ref", m.get("credit_no"));
            t.put("desc", "总额 " + money(toLong(m.get("total_minor"))) + "，已用 " + money(toLong(m.get("used_minor"))));
            t.put("amountMinor", m.get("total_minor"));
            timeline.add(t);
        }
        r.put("holdings", timeline);
        return r;
    }

    /** 概览：客户数、对公对私、KYC 待补、临期、高风险。 */
    public Map<String, Object> summary() {
        Map<String, Object> r = new LinkedHashMap<>();
        r.put("total", count("select count(*) from bank_customer where status <> ?", Enums.CustomerStatus.CLOSED.name()));
        r.put("enterprise", count("select count(*) from bank_customer where customer_type = ? and status <> ?",
                Enums.CustomerType.ENTERPRISE.name(), Enums.CustomerStatus.CLOSED.name()));
        r.put("individual", count("select count(*) from bank_customer where customer_type = ? and status <> ?",
                Enums.CustomerType.INDIVIDUAL.name(), Enums.CustomerStatus.CLOSED.name()));
        r.put("kycPending", count("select count(*) from bank_customer where kyc_status = ?",
                Enums.KycStatus.PENDING.name()));
        r.put("kycExpiring", count("select count(*) from bank_customer where kyc_expire_date is not null "
                + "and kyc_expire_date <= date_add(curdate(), interval ? day)", KYC_WARN_DAYS));
        r.put("highRisk", count("select count(*) from bank_customer where risk_level = ? and status <> ?",
                Enums.RiskLevel.HIGH.name(), Enums.CustomerStatus.CLOSED.name()));
        r.put("kycWarnDays", KYC_WARN_DAYS);
        return r;
    }

    /** 取客户，不存在直接报错。 */
    public BankCustomer require(String customerNo) {
        if (!StringUtils.hasText(customerNo)) {
            throw new BizException("客户号不能为空");
        }
        BankCustomer c = customers.findByNo(customerNo);
        if (c == null) {
            throw new BizException("客户不存在：" + customerNo);
        }
        return c;
    }

    /**
     * 按名称回填客户号：业务侧只拿到名称时用，取不到返回 null 不报错。
     *
     * @param customerName 客户名称
     * @return 客户号
     */
    public String customerNoOf(String customerName) {
        if (!StringUtils.hasText(customerName)) {
            return null;
        }
        BankCustomer c = customers.findByName(customerName.trim());
        return c == null ? null : c.getCustomerNo();
    }

    /** 解析枚举，空值用默认值。 */
    private <E extends Enum<E>> E parseEnum(Class<E> clazz, String text, E fallback, String what) {
        if (!StringUtils.hasText(text)) {
            return fallback;
        }
        try {
            return Enum.valueOf(clazz, text.trim().toUpperCase());
        } catch (IllegalArgumentException e) {
            throw new BizException("未知的" + what + "：" + text);
        }
    }

    /** 解析日期，空值用默认；格式错直接报。 */
    private static LocalDate parseDate(String text, LocalDate fallback) {
        if (!StringUtils.hasText(text)) {
            return fallback;
        }
        try {
            return LocalDate.parse(text.trim());
        } catch (RuntimeException e) {
            throw new BizException("日期格式应为 yyyy-MM-dd：" + text);
        }
    }

    /** 计数，出错按 0。 */
    private long count(String sql, Object... args) {
        try {
            Long n = jdbc.queryForObject(sql, Long.class, args);
            return n == null ? 0L : n;
        } catch (RuntimeException e) {
            log.warn("客户视图取数失败：{}", e.getMessage());
            return 0L;
        }
    }

    /** 空安全转 long。 */
    private static long toLong(Object v) {
        return v instanceof Number n ? n.longValue() : 0L;
    }

    /** 分转元展示。 */
    private static String money(long minor) {
        return BigDecimal.valueOf(minor).movePointLeft(2).setScale(2, RoundingMode.HALF_UP).toPlainString();
    }
}
