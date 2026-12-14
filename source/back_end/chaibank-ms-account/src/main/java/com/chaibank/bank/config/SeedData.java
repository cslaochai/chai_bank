package com.chaibank.config;

import com.chaibank.account.entity.BankAccount;
import com.chaibank.account.entity.BankTxn;
import com.chaibank.account.repository.BankAccountRepository;
import com.chaibank.account.repository.BankTxnRepository;
import com.chaibank.common.Enums;
import com.chaibank.common.IdGen;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.CommandLineRunner;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;

/**
 * 启动补数：补齐境外法人的账户，并给没有期初流水的账户补一笔 OPENING 入账。
 *
 * <p>不补期初，对账单的期初会是 0，跟账户余额对不上；
 * 不补境外账户，境外那套法人就只有 BIN 没有钱。
 */
@Slf4j
@Component
@Order(2)
@RequiredArgsConstructor
public class SeedData implements CommandLineRunner {

    private final BankAccountRepository accounts;
    private final BankTxnRepository txns;

    @Override
    public void run(String... args) {
        ensureOverseasAccounts();
        int created = 0;
        for (BankAccount account : accounts.listAll()) {
            if (txns.count(com.baomidou.mybatisplus.core.toolkit.Wrappers.<BankTxn>lambdaQuery()
                    .eq(BankTxn::getAccountNo, account.getAccountNo())) > 0) {
                continue;
            }
            BankTxn txn = new BankTxn();
            txn.setTxnNo(IdGen.next("BTX"));
            txn.setAccountNo(account.getAccountNo());
            txn.setDirection(Enums.Direction.CREDIT.name());
            txn.setAmountMinor(account.getBalanceMinor());
            txn.setBalanceAfterMinor(account.getBalanceMinor());
            txn.setCurrency(account.getCurrency());
            txn.setBizType(Enums.BizType.OPENING.name());
            txn.setCounterpartyName("期初结转");
            txn.setRemark("开户期初余额");
            txn.setOccurredAt(account.getOpenedAt() == null ? LocalDateTime.now() : account.getOpenedAt());
            txn.setCreatedAt(LocalDateTime.now());
            txns.save(txn);
            created++;
        }
        if (created > 0) {
            log.info("bank seed: 补齐期初流水 {} 户", created);
        }
    }

    /** 境外法人（CSB-SG）补两户：备付金与结算资金池。 */
    private void ensureOverseasAccounts() {
        openIfAbsent("6217000000000005", "ChaiBank 境外备付金户", "PIA_FX", "USD", 300_000_000L);
        openIfAbsent("6217000000000006", "ChaiBank 境外结算资金池", "SETTLE_POOL", "USD", 80_000_000L);
    }

    private void openIfAbsent(String accountNo, String name, String type, String currency, long balanceMinor) {
        if (accounts.findByAccountNo(accountNo).isPresent()) {
            return;
        }
        BankAccount account = new BankAccount();
        account.setAccountNo(accountNo);
        account.setAccountName(name);
        account.setOrgNo("CSB-SG");
        account.setAccountType(type);
        account.setCurrency(currency);
        account.setBalanceMinor(balanceMinor);
        account.setAvailableMinor(balanceMinor);
        account.setStatus("ACTIVE");
        account.setOwnerRef("CSB-SG");
        account.setOpenedAt(LocalDateTime.now());
        account.setCreatedAt(LocalDateTime.now());
        account.setUpdatedAt(LocalDateTime.now());
        accounts.save(account);
        log.info("bank seed: 新增境外账户 {} {} {}", accountNo, name, currency);
    }
}