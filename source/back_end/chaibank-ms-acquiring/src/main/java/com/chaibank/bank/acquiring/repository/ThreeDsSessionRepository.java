package com.chaibank.acquiring.repository;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.chaibank.acquiring.entity.ThreeDsSession;
import com.chaibank.acquiring.mapper.ThreeDsSessionMapper;
import org.springframework.stereotype.Repository;

import java.util.Optional;

/** 3DS 会话仓储。 */
@Repository
public class ThreeDsSessionRepository extends ServiceImpl<ThreeDsSessionMapper, ThreeDsSession> {

    /** 按 3DSServerTransID 取。 */
    public Optional<ThreeDsSession> findByTransId(String transId) {
        return Optional.ofNullable(getOne(Wrappers.<ThreeDsSession>lambdaQuery()
                .eq(ThreeDsSession::getTransId, transId)));
    }

    /** 最近的会话，按创建时间倒序，给认证记录页用。 */
    public java.util.List<ThreeDsSession> recent(int limit) {
        return list(Wrappers.<ThreeDsSession>lambdaQuery()
                .orderByDesc(ThreeDsSession::getId)
                .last("limit " + Math.max(1, Math.min(limit, 500))));
    }

    /** 按授权号取最近一条。 */
    public Optional<ThreeDsSession> findLatestByAuth(String authNo) {
        return Optional.ofNullable(getOne(Wrappers.<ThreeDsSession>lambdaQuery()
                .eq(ThreeDsSession::getAuthNo, authNo)
                .orderByDesc(ThreeDsSession::getId)
                .last("limit 1")));
    }
}