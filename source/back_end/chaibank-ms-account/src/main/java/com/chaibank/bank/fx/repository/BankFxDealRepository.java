package com.chaibank.fx.repository;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.chaibank.fx.entity.BankFxDeal;
import com.chaibank.fx.mapper.BankFxDealMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Repository;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

/** 成交仓储：列表、按日汇总、按方向汇总。 */
@Repository
@RequiredArgsConstructor
public class BankFxDealRepository {

    private final BankFxDealMapper mapper;

    /** 成交列表，可按方向过滤。 */
    public List<BankFxDeal> list(String dealType, int limit) {
        return mapper.selectList(Wrappers.<BankFxDeal>lambdaQuery()
                .eq(dealType != null && !dealType.isBlank(), BankFxDeal::getDealType, dealType)
                .orderByDesc(BankFxDeal::getDealId)
                .last("LIMIT " + Math.min(Math.max(limit, 1), 500)));
    }

    /** 按编号取。 */
    public BankFxDeal findByNo(String dealNo) {
        return mapper.selectOne(Wrappers.<BankFxDeal>lambdaQuery()
                .eq(BankFxDeal::getDealNo, dealNo).last("LIMIT 1"));
    }

    /** 保存。 */
    public void save(BankFxDeal deal) {
        mapper.insert(deal);
    }

    /** 当日成交笔数与两个方向的人民币金额。 */
    public Map<String, Object> summaryOfDay(LocalDate date) {
        LocalDateTime from = date.atStartOfDay();
        LocalDateTime to = from.plusDays(1);
        List<BankFxDeal> list = mapper.selectList(Wrappers.<BankFxDeal>lambdaQuery()
                .ge(BankFxDeal::getCreatedAt, from)
                .lt(BankFxDeal::getCreatedAt, to));
        long settle = 0;
        long purchase = 0;
        long fee = 0;
        for (BankFxDeal d : list) {
            if ("SETTLE".equals(d.getDealType())) {
                settle += d.getSettleMinor() == null ? 0 : d.getSettleMinor();
            } else {
                purchase += d.getSettleMinor() == null ? 0 : d.getSettleMinor();
            }
            fee += d.getFeeMinor() == null ? 0 : d.getFeeMinor();
        }
        return Map.of(
                "date", date.toString(),
                "count", list.size(),
                "settleCnyMinor", settle,
                "purchaseCnyMinor", purchase,
                "feeMinor", fee);
    }
}