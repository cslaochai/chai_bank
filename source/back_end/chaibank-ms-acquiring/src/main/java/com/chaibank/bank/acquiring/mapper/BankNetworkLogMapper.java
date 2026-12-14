package com.chaibank.acquiring.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.chaibank.acquiring.entity.BankNetworkLog;
import org.apache.ibatis.annotations.Mapper;

/** 网络管理报文日志 Mapper。 */
@Mapper
public interface BankNetworkLogMapper extends BaseMapper<BankNetworkLog> {
}