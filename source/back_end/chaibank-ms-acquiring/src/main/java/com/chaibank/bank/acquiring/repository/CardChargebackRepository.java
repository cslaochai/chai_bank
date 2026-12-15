package com.chaibank.acquiring.repository;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.chaibank.acquiring.entity.CardChargeback;
import com.chaibank.acquiring.mapper.CardChargebackMapper;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

/** 拒付单仓储。 */
@Repository
public class CardChargebackRepository extends ServiceImpl<CardChargebackMapper, CardChargeback> {

    /** 按拒付单号取。 */
    public Optional<CardChargeback> findByNo(String chargebackNo) {
        return Optional.ofNullable(getOne(Wrappers.<CardChargeback>lambdaQuery()
                .eq(CardChargeback::getChargebackNo, chargebackNo)));
    }

    /** 最近拒付单，可按状态过滤。 */
    public List<CardChargeback> listRecent(String status, int limit) {
        return list(Wrappers.<CardChargeback>lambdaQuery()
                .eq(status != null && !status.isBlank(), CardChargeback::getStatus, status)
                .orderByDesc(CardChargeback::getCreatedAt)
                .last("limit " + Math.min(Math.max(limit, 1), 200)));
    }

    /** 同一原授权下所有拒付单（用于累计金额与在途校验）。 */
    public List<CardChargeback> listByAuth(String authNo) {
        return list(Wrappers.<CardChargeback>lambdaQuery()
                .eq(CardChargeback::getAuthNo, authNo));
    }
}