package com.chaibank.interest.repository;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.chaibank.common.Enums;
import com.chaibank.interest.entity.BankInterestAccrual;
import com.chaibank.interest.mapper.BankInterestAccrualMapper;
import org.springframework.stereotype.Repository;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/** 活期计提仓储。 */
@Repository
public class BankInterestAccrualRepository extends ServiceImpl<BankInterestAccrualMapper, BankInterestAccrual> {

    /** 某户某日是否已计提。 */
    public Optional<BankInterestAccrual> find(String accountNo, LocalDate bizDate) {
        return Optional.ofNullable(getOne(Wrappers.<BankInterestAccrual>lambdaQuery()
                .eq(BankInterestAccrual::getAccountNo, accountNo)
                .eq(BankInterestAccrual::getBizDate, bizDate)));
    }

    /** 某户全部未结息明细。 */
    public List<BankInterestAccrual> listPending(String accountNo) {
        return list(Wrappers.<BankInterestAccrual>lambdaQuery()
                .eq(BankInterestAccrual::getAccountNo, accountNo)
                .eq(BankInterestAccrual::getStatus, Enums.AccrualStatus.ACCRUED.name())
                .orderByAsc(BankInterestAccrual::getBizDate));
    }

    /** 各户待结息汇总。 */
    public List<Map<String, Object>> sumPending() {
        return baseMapper.sumPending();
    }

    /** 按账号查明细，最新在前。 */
    public List<BankInterestAccrual> listByAccount(String accountNo, int limit) {
        return list(Wrappers.<BankInterestAccrual>lambdaQuery()
                .eq(BankInterestAccrual::getAccountNo, accountNo)
                .orderByDesc(BankInterestAccrual::getBizDate)
                .last("limit " + Math.max(1, Math.min(limit, 500))));
    }
}
