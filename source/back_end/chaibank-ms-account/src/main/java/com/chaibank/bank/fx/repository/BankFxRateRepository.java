package com.chaibank.fx.repository;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.chaibank.fx.entity.BankFxRate;
import com.chaibank.fx.mapper.BankFxRateMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Repository;

import java.time.LocalDateTime;
import java.util.List;

/** 牌价仓储：取某币对在指定时点之前最新的一条。 */
@Repository
@RequiredArgsConstructor
public class BankFxRateRepository {

    private final BankFxRateMapper mapper;

    /** 最新一条牌价，没有返回 null。 */
    public BankFxRate latest(String pairCode) {
        List<BankFxRate> list = mapper.selectList(Wrappers.<BankFxRate>lambdaQuery()
                .eq(BankFxRate::getPairCode, pairCode)
                .le(BankFxRate::getEffectiveAt, LocalDateTime.now())
                .orderByDesc(BankFxRate::getEffectiveAt)
                .last("LIMIT 1"));
        return list.isEmpty() ? null : list.get(0);
    }

    /** 各币对的最新一条，用于牌价牌面展示。 */
    public List<BankFxRate> latestOfEachPair() {
        List<String> pairs = mapper.selectList(Wrappers.<BankFxRate>lambdaQuery()
                        .select(BankFxRate::getPairCode)
                        .groupBy(BankFxRate::getPairCode))
                .stream().map(BankFxRate::getPairCode).distinct().toList();
        return pairs.stream().map(this::latest).filter(java.util.Objects::nonNull).toList();
    }

    /** 某币对的历史牌价，按时间倒序。 */
    public List<BankFxRate> history(String pairCode, int limit) {
        return mapper.selectList(Wrappers.<BankFxRate>lambdaQuery()
                .eq(BankFxRate::getPairCode, pairCode)
                .orderByDesc(BankFxRate::getEffectiveAt)
                .last("LIMIT " + Math.min(Math.max(limit, 1), 200)));
    }

    /** 保存一条牌价。 */
    public void save(BankFxRate rate) {
        mapper.insert(rate);
    }
}