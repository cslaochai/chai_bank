package com.chaibank.operator.repository;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.chaibank.operator.entity.BankOperatorAccount;
import com.chaibank.operator.mapper.BankOperatorAccountMapper;
import org.springframework.stereotype.Repository;

import java.util.List;

/** 操作员账户授权仓储。 */
@Repository
public class BankOperatorAccountRepository extends ServiceImpl<BankOperatorAccountMapper, BankOperatorAccount> {

    /** 某操作员的授权账户。 */
    public List<BankOperatorAccount> listByOp(String opNo) {
        return list(Wrappers.<BankOperatorAccount>lambdaQuery()
                .eq(BankOperatorAccount::getOpNo, opNo)
                .orderByAsc(BankOperatorAccount::getAccountNo));
    }

    /** 某操作员对某账户有没有付款权。 */
    public boolean canPay(String opNo, String accountNo) {
        return count(Wrappers.<BankOperatorAccount>lambdaQuery()
                .eq(BankOperatorAccount::getOpNo, opNo)
                .eq(BankOperatorAccount::getAccountNo, accountNo)
                .eq(BankOperatorAccount::getCanPay, 1)) > 0;
    }
}