package com.chaibank.operator.repository;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.chaibank.operator.entity.BankOperator;
import com.chaibank.operator.mapper.BankOperatorMapper;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

/** 操作员仓储。 */
@Repository
public class BankOperatorRepository extends ServiceImpl<BankOperatorMapper, BankOperator> {

    /** 按登录名取，转账单上的 maker / checker 都用登录名。 */
    public Optional<BankOperator> findByLoginName(String loginName) {
        return Optional.ofNullable(getOne(Wrappers.<BankOperator>lambdaQuery()
                .eq(BankOperator::getLoginName, loginName)));
    }

    /** 按编号取。 */
    public Optional<BankOperator> findByNo(String opNo) {
        return Optional.ofNullable(getOne(Wrappers.<BankOperator>lambdaQuery()
                .eq(BankOperator::getOpNo, opNo)));
    }

    /** 列表：角色、状态、法人可空，只看启用的也有。 */
    public List<BankOperator> list(String role, String status, String orgNo) {
        return list(Wrappers.<BankOperator>lambdaQuery()
                .eq(role != null && !role.isBlank(), BankOperator::getRole, role)
                .eq(status != null && !status.isBlank(), BankOperator::getStatus, status)
                .eq(orgNo != null && !orgNo.isBlank(), BankOperator::getOrgNo, orgNo)
                .orderByAsc(BankOperator::getOpNo));
    }
}