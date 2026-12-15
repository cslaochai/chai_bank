package com.chaibank.interest.repository;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.chaibank.common.Enums;
import com.chaibank.interest.entity.BankDemandRate;
import com.chaibank.interest.mapper.BankDemandRateMapper;
import org.springframework.stereotype.Repository;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

/** 活期利率仓储：取当日生效的挂牌利率。 */
@Repository
public class BankDemandRateRepository extends ServiceImpl<BankDemandRateMapper, BankDemandRate> {

    /** 某个币种在指定日期生效的利率，取生效日不晚于该日的最近一条。 */
    public Optional<BankDemandRate> effective(String currency, LocalDate date) {
        return Optional.ofNullable(getOne(Wrappers.<BankDemandRate>lambdaQuery()
                .eq(BankDemandRate::getCurrency, currency)
                .eq(BankDemandRate::getStatus, Enums.RateStatus.ACTIVE.name())
                .le(BankDemandRate::getEffectiveFrom, date)
                .orderByDesc(BankDemandRate::getEffectiveFrom)
                .last("limit 1")));
    }

    /** 全部生效利率，页面展示用。 */
    public List<BankDemandRate> listActive() {
        return list(Wrappers.<BankDemandRate>lambdaQuery()
                .eq(BankDemandRate::getStatus, Enums.RateStatus.ACTIVE.name())
                .orderByAsc(BankDemandRate::getCurrency));
    }
}
