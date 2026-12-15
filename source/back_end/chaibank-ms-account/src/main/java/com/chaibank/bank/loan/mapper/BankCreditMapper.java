package com.chaibank.loan.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.chaibank.loan.entity.BankCredit;
import org.apache.ibatis.annotations.Mapper;

/** 授信额度。 */
@Mapper
public interface BankCreditMapper extends BaseMapper<BankCredit> {
}