package com.chaibank.acquiring.repository;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.chaibank.acquiring.entity.CardAuth;
import com.chaibank.acquiring.mapper.CardAuthMapper;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

/** 授权流水仓储。 */
@Repository
public class CardAuthRepository extends ServiceImpl<CardAuthMapper, CardAuth> {

    /** 按请求方流水取，幂等用。 */
    public Optional<CardAuth> findByRequestId(String requestId) {
        return Optional.ofNullable(getOne(Wrappers.<CardAuth>lambdaQuery()
                .eq(CardAuth::getRequestId, requestId)
                .last("limit 1")));
    }

    /** 按授权号取。 */
    public Optional<CardAuth> findByAuthNo(String authNo) {
        return Optional.ofNullable(getOne(Wrappers.<CardAuth>lambdaQuery()
                .eq(CardAuth::getAuthNo, authNo)));
    }

    /** 最近的授权流水，供观察台轮询。 */
    public List<CardAuth> listRecent(int limit) {
        return list(Wrappers.<CardAuth>lambdaQuery()
                .orderByDesc(CardAuth::getCreatedAt)
                .last("limit " + limit));
    }
}