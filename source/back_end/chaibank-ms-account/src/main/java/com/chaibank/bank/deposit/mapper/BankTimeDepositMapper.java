package com.chaibank.deposit.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.chaibank.deposit.entity.BankTimeDeposit;
import org.apache.ibatis.annotations.Mapper;

/** 定期存单 Mapper。 */
@Mapper
public interface BankTimeDepositMapper extends BaseMapper<BankTimeDeposit> {
}