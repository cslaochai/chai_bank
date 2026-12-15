package com.chaibank.account.repository;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.chaibank.account.entity.BankAccount;
import com.chaibank.account.mapper.BankAccountMapper;
import com.chaibank.common.Enums;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

/** 账户仓储：按账号与类型取数。 */
@Repository
public class BankAccountRepository extends ServiceImpl<BankAccountMapper, BankAccount> {

    /** 按账号查。 */
    public Optional<BankAccount> findByAccountNo(String accountNo) {
        return Optional.ofNullable(getOne(Wrappers.<BankAccount>lambdaQuery()
                .eq(BankAccount::getAccountNo, accountNo)));
    }

    /** 全部账户，备付金户排在前面。 */
    public List<BankAccount> listAll() {
        return list(Wrappers.<BankAccount>lambdaQuery().orderByAsc(BankAccount::getAccountType));
    }

    /** 按类型取一个账户，用于入账时未指定账号的兜底。 */
    public Optional<BankAccount> findFirstByType(String accountType) {
        return Optional.ofNullable(getOne(Wrappers.<BankAccount>lambdaQuery()
                .eq(BankAccount::getAccountType, accountType)
                .last("limit 1")));
    }

    /** 按归属方取账户。 */
    public List<BankAccount> listByOwner(String ownerRef) {
        return list(Wrappers.<BankAccount>lambdaQuery().eq(BankAccount::getOwnerRef, ownerRef));
    }

    /** 按法人取账户。 */
    public List<BankAccount> listByOrg(String orgNo) {
        return list(Wrappers.<BankAccount>lambdaQuery()
                .eq(BankAccount::getOrgNo, orgNo)
                .orderByAsc(BankAccount::getAccountType));
    }

    /** 按客户号取账户，销户的排在后面。 */
    public List<BankAccount> listByCustomer(String customerNo) {
        return list(Wrappers.<BankAccount>lambdaQuery()
                .eq(BankAccount::getCustomerNo, customerNo)
                .orderByAsc(BankAccount::getStatus)
                .orderByAsc(BankAccount::getAccountType));
    }

    /** 判断同一客户同币种同类型下是否已有未销户的账户。 */
    public boolean existsOpen(String customerNo, String accountType, String currency) {
        return count(Wrappers.<BankAccount>lambdaQuery()
                .eq(BankAccount::getCustomerNo, customerNo)
                .eq(BankAccount::getAccountType, accountType)
                .eq(BankAccount::getCurrency, currency)
                .ne(BankAccount::getStatus, Enums.AccountStatus.CLOSED.name())) > 0;
    }

    /** 取 6217 开头账号里的最大账号，用于顺延发号。 */
    public String maxCustomerAccountNo() {
        BankAccount one = getOne(Wrappers.<BankAccount>lambdaQuery()
                .likeRight(BankAccount::getAccountNo, ACCOUNT_PREFIX)
                .orderByDesc(BankAccount::getAccountNo)
                .last("limit 1"));
        return one == null ? null : one.getAccountNo();
    }

    /** 对客账号前缀。 */
    public static final String ACCOUNT_PREFIX = "6217";
}