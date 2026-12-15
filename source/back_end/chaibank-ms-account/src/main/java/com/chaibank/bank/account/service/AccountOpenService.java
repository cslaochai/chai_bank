package com.chaibank.account.service;

import com.chaibank.account.dto.AccountOpenDTO;
import com.chaibank.account.dto.DepositDTO;
import com.chaibank.account.dto.InternalAccountOpenDTO;
import com.chaibank.account.entity.BankAccount;
import com.chaibank.account.repository.BankAccountRepository;
import com.chaibank.common.BizException;
import com.chaibank.common.Enums;
import com.chaibank.customer.entity.BankCustomer;
import com.chaibank.customer.service.CustomerService;
import com.chaibank.org.service.BankOrgService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Locale;

/**
 * 对客开户与关户。
 *
 * <p>账户挂在客户号上，客户必须先建档并处于正常状态；关户前账户余额与可用余额都要清零，
 * 并且不能有在途冻结，避免关户后还有钱找不回来。</p>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class AccountOpenService {

    private final BankAccountRepository accounts;
    private final CustomerService customerService;
    private final BankOrgService orgService;
    private final BankAccountService accountService;

    /** 内部户未指定归属方时的默认值：银行自有账户。 */
    private static final String SELF_OWNER = "BANK_SELF";

    /** 对公开户时默认账户类型。 */
    @Value("${chaibank.account.default-type:CORPORATE_SETTLE}")
    private String defaultType;

    /** 默认币种。 */
    @Value("${chaibank.account.default-currency:CNY}")
    private String defaultCurrency;

    /** 开户是否要求 KYC 已通过。 */
    @Value("${chaibank.account.require-kyc:true}")
    private boolean requireKyc;

    /** 支持的币种白名单。 */
    @Value("${chaibank.account.currencies:CNY,USD,EUR,HKD,SGD}")
    private String currencies;

    /** 按客户号取名下账户。 */
    public List<BankAccount> listByCustomer(String customerNo) {
        return accounts.listByCustomer(customerNo);
    }

    /** 开户。 */
    @Transactional
    public BankAccount open(AccountOpenDTO dto) {
        String customerNo = trim(dto.customerNo());
        if (customerNo == null) {
            throw new BizException("客户号不能为空，请先在客户管理里建档");
        }
        BankCustomer customer = customerService.require(customerNo);
        if (!Enums.CustomerStatus.ACTIVE.name().equals(customer.getStatus())) {
            throw new BizException("客户当前状态为「" + Enums.CustomerStatus.valueOf(customer.getStatus()).label()
                    + "」，不能开户");
        }
        if (requireKyc && !Enums.KycStatus.PASSED.name().equals(customer.getKycStatus())) {
            throw new BizException("客户尽调未通过（当前「"
                    + Enums.KycStatus.valueOf(customer.getKycStatus()).label() + "」），不能开户");
        }

        String type = trim(dto.accountType());
        if (type == null) {
            type = defaultType;
        }
        Enums.AccountType accountType;
        try {
            accountType = Enums.AccountType.valueOf(type.toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            throw new BizException("账户类型不存在：" + type);
        }
        if (!accountType.customerFacing()) {
            throw new BizException("「" + accountType.label() + "」是内部账户，不能开在客户名下");
        }

        String currency = trim(dto.currency());
        currency = currency == null ? defaultCurrency : currency.toUpperCase(Locale.ROOT);
        if (!allowedCurrencies().contains(currency)) {
            throw new BizException("不支持的币种：" + currency);
        }
        if (accounts.existsOpen(customerNo, accountType.name(), currency)) {
            throw new BizException("该客户已有同类型同币种账户在正常使用：" + accountType.label() + " " + currency);
        }

        String orgNo = trim(dto.orgNo());
        if (orgNo == null) {
            orgNo = customer.getOrgNo();
        }

        String accountName = trim(dto.accountName());
        if (accountName == null) {
            accountName = customer.getCustomerName() + "-" + accountType.label();
        }

        BankAccount a = new BankAccount();
        a.setAccountNo(nextAccountNo());
        a.setAccountName(accountName);
        a.setOrgNo(orgNo);
        a.setAccountType(accountType.name());
        a.setCurrency(currency);
        a.setBalanceMinor(0L);
        a.setAvailableMinor(0L);
        a.setStatus(Enums.AccountStatus.ACTIVE.name());
        a.setOwnerRef(customerNo);
        a.setCustomerNo(customerNo);
        a.setOpenedAt(LocalDateTime.now());
        a.setCreatedAt(LocalDateTime.now());
        a.setUpdatedAt(LocalDateTime.now());
        accounts.save(a);
        log.info("开户成功 accountNo={} customer={} type={} currency={} operator={}",
                a.getAccountNo(), customerNo, accountType.name(), currency, dto.operator());
        return a;
    }

    /**
     * 内部户开户：备付金、结算资金池、营运户、商户结算户。
     *
     * <p>内部户不挂客户，只挂法人；发卡备付金、卡对卡清算资金池、卡对卡收款商户结算户
     * 都从这里开。开完若带了期初金额，直接走柜面入金落一笔 OPENING 流水，
     * 免得账户有余额却没有第一笔账、走势图和期初对不上。
     *
     * @param dto 入参
     * @return 开户后的账户
     */
    @Transactional
    public BankAccount openInternal(InternalAccountOpenDTO dto) {
        String orgNo = trim(dto.orgNo());
        if (orgNo == null) {
            throw new BizException("内部户必须指定归属法人");
        }
        orgService.require(orgNo);

        String type = trim(dto.accountType());
        if (type == null) {
            throw new BizException("请选择内部账户类型");
        }
        Enums.AccountType accountType;
        try {
            accountType = Enums.AccountType.valueOf(type.toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            throw new BizException("账户类型不存在：" + type);
        }
        if (accountType.customerFacing()) {
            throw new BizException("「" + accountType.label() + "」是对客账户，请走对客开户");
        }

        String currency = trim(dto.currency());
        currency = currency == null ? defaultCurrency : currency.toUpperCase(Locale.ROOT);
        if (!allowedCurrencies().contains(currency)) {
            throw new BizException("不支持的币种：" + currency);
        }

        String ownerRef = trim(dto.ownerRef());
        ownerRef = ownerRef == null ? SELF_OWNER : ownerRef;
        if (accounts.existsOpenByOrg(orgNo, accountType.name(), currency, ownerRef)) {
            throw new BizException(orgNo + " 已有同类型同币种的内部户在正常使用：" + accountType.label()
                    + " " + currency + "（" + ownerRef + "）");
        }

        String accountName = trim(dto.accountName());
        if (accountName == null) {
            accountName = orgService.nameOf(orgNo) + "-" + accountType.label();
        }

        long opening = dto.openingMinor() == null ? 0L : dto.openingMinor();
        if (opening < 0) {
            throw new BizException("期初余额不能为负数");
        }

        BankAccount a = new BankAccount();
        a.setAccountNo(nextAccountNo());
        a.setAccountName(accountName);
        a.setOrgNo(orgNo);
        a.setAccountType(accountType.name());
        a.setCurrency(currency);
        a.setBalanceMinor(0L);
        a.setAvailableMinor(0L);
        a.setStatus(Enums.AccountStatus.ACTIVE.name());
        a.setOwnerRef(ownerRef);
        a.setOpenedAt(LocalDateTime.now());
        a.setCreatedAt(LocalDateTime.now());
        a.setUpdatedAt(LocalDateTime.now());
        accounts.save(a);
        log.info("内部户开户成功 accountNo={} org={} type={} currency={} owner={} operator={}",
                a.getAccountNo(), orgNo, accountType.name(), currency, ownerRef, dto.operator());

        if (opening > 0) {
            accountService.deposit(new DepositDTO(a.getAccountNo(), opening, currency,
                    "OPEN-" + a.getAccountNo(), Enums.BizType.OPENING.name(),
                    "期初结转", trim(dto.remark()) == null ? "开户期初余额" : dto.remark()));
        }
        return accounts.findByAccountNo(a.getAccountNo()).orElse(a);
    }

    /** 关户。 */
    @Transactional
    public BankAccount close(String accountNo, String reason, String operator) {
        BankAccount a = accounts.findByAccountNo(accountNo)
                .orElseThrow(() -> new BizException("账户不存在：" + accountNo));
        if (Enums.AccountStatus.CLOSED.name().equals(a.getStatus())) {
            throw new BizException("账户已销户：" + accountNo);
        }
        if (a.getBalanceMinor() != null && a.getBalanceMinor() != 0L) {
            throw new BizException("账户余额不为零（" + a.getBalanceMinor() + " 分），不能关户");
        }
        if (a.getAvailableMinor() != null && a.getAvailableMinor() != 0L) {
            throw new BizException("账户可用余额不为零（" + a.getAvailableMinor() + " 分），不能关户");
        }
        a.setStatus(Enums.AccountStatus.CLOSED.name());
        a.setCloseReason(trim(reason) == null ? "客户申请销户" : reason);
        a.setClosedAt(LocalDateTime.now());
        a.setUpdatedAt(LocalDateTime.now());
        accounts.updateById(a);
        log.info("关户成功 accountNo={} reason={} operator={}", accountNo, a.getCloseReason(), operator);
        return a;
    }

    /** 顺延发号：6217 + 12 位序号，保持 16 位账号长度。 */
    private String nextAccountNo() {
        String prefix = BankAccountRepository.ACCOUNT_PREFIX;
        String max = accounts.maxCustomerAccountNo();
        long seq = 1L;
        if (max != null && max.length() > prefix.length()) {
            try {
                seq = Long.parseLong(max.substring(prefix.length())) + 1;
            } catch (NumberFormatException e) {
                log.warn("账号后缀无法解析，回退从 1 开始：{}", max);
            }
        }
        return prefix + String.format("%012d", seq);
    }

    private List<String> allowedCurrencies() {
        return List.of(currencies.split(",")).stream().map(s -> s.trim().toUpperCase(Locale.ROOT)).toList();
    }

    private String trim(String s) {
        if (!StringUtils.hasText(s)) {
            return null;
        }
        return s.trim();
    }
}