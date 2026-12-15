package com.chaibank.account.repository;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.chaibank.account.entity.BankAccountFreeze;
import com.chaibank.account.mapper.BankAccountFreezeMapper;
import org.springframework.stereotype.Repository;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

/** 冻结登记仓储。 */
@Repository
public class BankAccountFreezeRepository extends ServiceImpl<BankAccountFreezeMapper, BankAccountFreeze> {

    /** 按编号查。 */
    public Optional<BankAccountFreeze> findByNo(String freezeNo) {
        return Optional.ofNullable(getOne(Wrappers.<BankAccountFreeze>lambdaQuery()
                .eq(BankAccountFreeze::getFreezeNo, freezeNo)));
    }

    /** 列表，可按账号与状态过滤，新单在前。 */
    public List<BankAccountFreeze> list(String accountNo, String status, String freezeType) {
        return list(Wrappers.<BankAccountFreeze>lambdaQuery()
                .eq(accountNo != null && !accountNo.isBlank(), BankAccountFreeze::getAccountNo, accountNo)
                .eq(status != null && !status.isBlank(), BankAccountFreeze::getStatus, status)
                .eq(freezeType != null && !freezeType.isBlank(), BankAccountFreeze::getFreezeType, freezeType)
                .orderByDesc(BankAccountFreeze::getCreatedAt));
    }

    /** 某账户在冻的登记，出款前校验用。 */
    public List<BankAccountFreeze> listActive(String accountNo) {
        return list(Wrappers.<BankAccountFreeze>lambdaQuery()
                .eq(BankAccountFreeze::getAccountNo, accountNo)
                .eq(BankAccountFreeze::getStatus, "ACTIVE"));
    }

    /** 某账户已冻结中的金额合计（只算部分冻结）。 */
    public long sumActivePartial(String accountNo) {
        return listActive(accountNo).stream()
                .filter(f -> "PARTIAL".equals(f.getFreezeType()))
                .mapToLong(f -> f.getAmountMinor() == null ? 0L : f.getAmountMinor())
                .sum();
    }

    /** 已到期但还挂着 ACTIVE 的登记，调度器扫出来自动解冻。 */
    public List<BankAccountFreeze> listDue(LocalDateTime now) {
        return list(Wrappers.<BankAccountFreeze>lambdaQuery()
                .eq(BankAccountFreeze::getStatus, "ACTIVE")
                .isNotNull(BankAccountFreeze::getExpireAt)
                .le(BankAccountFreeze::getExpireAt, now));
    }

    /** 各状态计数。 */
    public long countByStatus(String status) {
        return count(Wrappers.<BankAccountFreeze>lambdaQuery()
                .eq(BankAccountFreeze::getStatus, status));
    }
}