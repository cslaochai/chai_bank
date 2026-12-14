package com.csb.bank.acquiring.repository;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.csb.bank.acquiring.entity.BankNetworkLog;
import com.csb.bank.acquiring.mapper.BankNetworkLogMapper;
import org.springframework.stereotype.Repository;

import java.util.List;

/** 网络管理报文日志仓储。 */
@Repository
public class BankNetworkLogRepository extends ServiceImpl<BankNetworkLogMapper, BankNetworkLog> {

    /** 最近的报文记录，观察台轮询用。 */
    public List<BankNetworkLog> listRecent(int limit) {
        return list(Wrappers.<BankNetworkLog>lambdaQuery()
                .orderByDesc(BankNetworkLog::getId)
                .last("limit " + limit));
    }
}