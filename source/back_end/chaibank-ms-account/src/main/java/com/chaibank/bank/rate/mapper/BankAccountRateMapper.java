package com.chaibank.rate.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.chaibank.rate.entity.BankAccountRate;
import org.apache.ibatis.annotations.Mapper;

/** 账户利率协议表。 */
@Mapper
public interface BankAccountRateMapper extends BaseMapper<BankAccountRate> {
}