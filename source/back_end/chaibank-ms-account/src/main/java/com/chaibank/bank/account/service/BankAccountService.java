package com.chaibank.account.service;

import com.baomidou.mybatisplus.core.metadata.IPage;
import com.chaibank.account.dto.DepositDTO;
import com.chaibank.account.entity.BankAccount;
import com.chaibank.account.entity.BankTxn;
import com.chaibank.account.mapper.BankAccountMapper;
import com.chaibank.account.mapper.BankTxnMapper;
import com.chaibank.account.repository.BankAccountRepository;
import com.chaibank.account.repository.BankTxnRepository;
import com.chaibank.common.BizException;
import com.chaibank.common.Enums;
import com.chaibank.common.IdGen;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

/** 账户域：余额、流水、入账（清算入账与柜面入金共用）。 */
@Slf4j
@Service
@RequiredArgsConstructor
public class BankAccountService {

    private final BankAccountRepository accounts;
    private final BankTxnRepository txns;
    private final BankAccountMapper accountMapper;
    private final BankTxnMapper txnMapper;

    /** 账户列表。 */
    public List<BankAccount> listAccounts() {
        return accounts.listAll();
    }

    /** 按法人过滤的账户列表，orgNo 为空则返回全部。 */
    public List<BankAccount> listAccounts(String orgNo) {
        if (orgNo == null || orgNo.isBlank()) {
            return accounts.listAll();
        }
        return accounts.listByOrg(orgNo);
    }

    /** 取账户，不存在直接报错。 */
    public BankAccount require(String accountNo) {
        return accounts.findByAccountNo(accountNo)
                .orElseThrow(() -> new BizException("账户不存在：" + accountNo));
    }

    /** 分页流水。 */
    public IPage<BankTxn> pageTxns(String accountNo, LocalDate from, LocalDate to, int page, int size) {
        return txns.page(accountNo, from, to, page, size);
    }

    /** 某账户某日流水，对账单与 CSV 共用。 */
    public List<BankTxn> listDayTxns(String accountNo, LocalDate date) {
        return txns.listOfDay(accountNo, date);
    }

    /**
     * 入账：同一账号 + 业务类型 + 关联号只认一次，重复调用返回已有结果。
     *
     * @param dto 入参
     * @return 入账后的账户
     */
    @Transactional
    public BankAccount deposit(DepositDTO dto) {
        BankAccount account = require(dto.accountNo());
        if (!"ACTIVE".equals(account.getStatus())) {
            throw new BizException("账户状态不可入账：" + account.getStatus());
        }
        String bizType = dto.bizType() == null || dto.bizType().isBlank()
                ? Enums.BizType.ACQUIRING_SETTLE.name() : dto.bizType();
        if (txns.existsByRef(account.getAccountNo(), bizType, dto.refNo())) {
            log.info("入账重复请求，按幂等返回：{} {} {}", account.getAccountNo(), bizType, dto.refNo());
            return require(account.getAccountNo());
        }
        accountMapper.addBalance(account.getAccountNo(), dto.amountMinor());
        BankAccount after = require(account.getAccountNo());

        BankTxn txn = new BankTxn();
        txn.setTxnNo(IdGen.next("BTX"));
        txn.setAccountNo(account.getAccountNo());
        txn.setDirection(Enums.Direction.CREDIT.name());
        txn.setAmountMinor(dto.amountMinor());
        txn.setBalanceAfterMinor(after.getBalanceMinor());
        txn.setCurrency(dto.currency() == null || dto.currency().isBlank() ? account.getCurrency() : dto.currency());
        txn.setBizType(bizType);
        txn.setCounterpartyName(dto.counterpartyName());
        txn.setRefNo(dto.refNo());
        txn.setRemark(dto.remark());
        txn.setOccurredAt(LocalDateTime.now());
        txn.setCreatedAt(LocalDateTime.now());
        txns.save(txn);
        return after;
    }

    /** 当日收入/支出合计，供总览使用。 */
    public long sumCredit(String accountNo, LocalDate date) {
        return txnMapper.sumCredit(accountNo, date.toString());
    }

    /** 当日支出合计。 */
    public long sumDebit(String accountNo, LocalDate date) {
        return txnMapper.sumDebit(accountNo, date.toString());
    }

    /** 当日动账笔数。 */
    public long countOfDay(String accountNo, LocalDate date) {
        return txnMapper.countOfDay(accountNo, date.toString());
    }
}