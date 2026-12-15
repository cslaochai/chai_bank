package com.chaibank.rate.repository;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.chaibank.common.Enums;
import com.chaibank.rate.entity.BankAccountRate;
import com.chaibank.rate.mapper.BankAccountRateMapper;
import org.springframework.stereotype.Repository;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

/** 账户利率协议仓储。 */
@Repository
public class BankAccountRateRepository extends ServiceImpl<BankAccountRateMapper, BankAccountRate> {

    /** 账户在指定日期生效的协议：状态生效且落在生效区间内。 */
    public Optional<BankAccountRate> effective(String accountNo, LocalDate date) {
        return Optional.ofNullable(getOne(Wrappers.<BankAccountRate>lambdaQuery()
                .eq(BankAccountRate::getAccountNo, accountNo)
                .eq(BankAccountRate::getStatus, Enums.RateStatus.ACTIVE.name())
                .le(BankAccountRate::getEffectiveFrom, date)
                .and(w -> w.isNull(BankAccountRate::getEffectiveTo)
                        .or().ge(BankAccountRate::getEffectiveTo, date))
                .orderByDesc(BankAccountRate::getEffectiveFrom)
                .last("limit 1")));
    }

    /** 账户当前生效协议，签约前判断是否已有。 */
    public Optional<BankAccountRate> current(String accountNo) {
        return effective(accountNo, LocalDate.now());
    }

    /** 账户最新一份生效协议（不看生效日，未来生效的也算），签新协议时用来截断。 */
    public Optional<BankAccountRate> latest(String accountNo) {
        return Optional.ofNullable(getOne(Wrappers.<BankAccountRate>lambdaQuery()
                .eq(BankAccountRate::getAccountNo, accountNo)
                .eq(BankAccountRate::getStatus, Enums.RateStatus.ACTIVE.name())
                .orderByDesc(BankAccountRate::getEffectiveFrom)
                .orderByDesc(BankAccountRate::getId)
                .last("limit 1")));
    }

    /** 账户全部协议，倒序。 */
    public List<BankAccountRate> listByAccount(String accountNo) {
        return list(Wrappers.<BankAccountRate>lambdaQuery()
                .eq(BankAccountRate::getAccountNo, accountNo)
                .orderByDesc(BankAccountRate::getEffectiveFrom)
                .orderByDesc(BankAccountRate::getId));
    }

    /** 全部协议，页面按账户筛。 */
    public List<BankAccountRate> listAll() {
        return list(Wrappers.<BankAccountRate>lambdaQuery()
                .orderByDesc(BankAccountRate::getEffectiveFrom)
                .orderByDesc(BankAccountRate::getId));
    }

    /** 按协议编号取。 */
    public BankAccountRate byNo(String agreementNo) {
        return getOne(Wrappers.<BankAccountRate>lambdaQuery()
                .eq(BankAccountRate::getAgreementNo, agreementNo));
    }
}