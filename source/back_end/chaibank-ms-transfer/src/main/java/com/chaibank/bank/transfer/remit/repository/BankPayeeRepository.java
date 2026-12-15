package com.chaibank.transfer.remit.repository;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.chaibank.common.BizException;
import com.chaibank.transfer.remit.entity.BankPayee;
import com.chaibank.transfer.remit.mapper.BankPayeeMapper;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

/** 收款人簿仓储。 */
@Repository
public class BankPayeeRepository extends ServiceImpl<BankPayeeMapper, BankPayee> {

    /** 按法人列收款人，可按关键字模糊搜户名或账号。 */
    public List<BankPayee> listByOrg(String orgNo, String keyword) {
        return list(Wrappers.<BankPayee>lambdaQuery()
                .eq(orgNo != null && !orgNo.isBlank(), BankPayee::getOrgNo, orgNo)
                .and(keyword != null && !keyword.isBlank(), w -> w
                        .like(BankPayee::getPayeeName, keyword)
                        .or()
                        .like(BankPayee::getPayeeAccountNo, keyword))
                .orderByDesc(BankPayee::getCreatedAt));
    }

    /** 按编号取。 */
    public Optional<BankPayee> findByNo(String payeeNo) {
        return Optional.ofNullable(getOne(Wrappers.<BankPayee>lambdaQuery()
                .eq(BankPayee::getPayeeNo, payeeNo)));
    }

    /** 同法人下账号+行号唯一，重复维护直接拦。 */
    public void assertNoDuplicate(String orgNo, String accountNo, String bankCode) {
        boolean exists = count(Wrappers.<BankPayee>lambdaQuery()
                .eq(BankPayee::getOrgNo, orgNo)
                .eq(BankPayee::getPayeeAccountNo, accountNo)
                .eq(bankCode != null && !bankCode.isBlank(), BankPayee::getPayeeBankCode, bankCode)) > 0;
        if (exists) {
            throw new BizException("收款人已存在：" + accountNo);
        }
    }
}