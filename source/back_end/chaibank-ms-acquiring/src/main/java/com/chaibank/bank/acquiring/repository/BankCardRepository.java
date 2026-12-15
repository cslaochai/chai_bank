package com.chaibank.acquiring.repository;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.chaibank.acquiring.entity.BankCard;
import com.chaibank.acquiring.mapper.BankCardMapper;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

/** 卡片账户仓储。 */
@Repository
public class BankCardRepository extends ServiceImpl<BankCardMapper, BankCard> {

    /** 按卡号哈希取卡。 */
    public Optional<BankCard> findByHash(String cardNoHash) {
        return Optional.ofNullable(getOne(Wrappers.<BankCard>lambdaQuery()
                .eq(BankCard::getCardNoHash, cardNoHash)));
    }

    /** 按卡号掩码取卡（页面按掩码展示与操作）。 */
    public Optional<BankCard> findByMasked(String cardNoMasked) {
        return Optional.ofNullable(getOne(Wrappers.<BankCard>lambdaQuery()
                .eq(BankCard::getCardNoMasked, cardNoMasked)));
    }

    /** 卡列表，可按法人、状态过滤。 */
    public List<BankCard> listCards(String orgNo, String status, int limit) {
        return list(Wrappers.<BankCard>lambdaQuery()
                .eq(orgNo != null && !orgNo.isBlank(), BankCard::getOrgNo, orgNo)
                .eq(status != null && !status.isBlank(), BankCard::getStatus, status)
                .orderByDesc(BankCard::getOpenedAt)
                .last("limit " + Math.min(Math.max(limit, 1), 200)));
    }
}