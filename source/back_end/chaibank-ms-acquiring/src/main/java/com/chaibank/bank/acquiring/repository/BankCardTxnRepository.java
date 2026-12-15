package com.chaibank.acquiring.repository;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.chaibank.acquiring.entity.BankCardTxn;
import com.chaibank.acquiring.mapper.BankCardTxnMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Repository;

import java.util.List;

/** 卡交易流水仓储。 */
@Repository
@RequiredArgsConstructor
public class BankCardTxnRepository {

    private final BankCardTxnMapper mapper;

    /** 某张卡最近流水。 */
    public List<BankCardTxn> listByCard(String cardNoMasked, int limit) {
        return mapper.selectList(new LambdaQueryWrapper<BankCardTxn>()
                .eq(BankCardTxn::getCardNoMasked, cardNoMasked)
                .orderByDesc(BankCardTxn::getCreatedAt)
                .last("limit " + limit));
    }

    /** 新增。 */
    public void save(BankCardTxn txn) {
        mapper.insert(txn);
    }
}