package com.chaibank.deposit.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.chaibank.deposit.entity.BankDepositRate;
import org.apache.ibatis.annotations.Mapper;

/** 存款利率档 Mapper。 */
@Mapper
public interface BankDepositRateMapper extends BaseMapper<BankDepositRate> {
}