package com.chaibank.account.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.chaibank.account.entity.BankAccountFreeze;
import org.apache.ibatis.annotations.Mapper;

/** 冻结登记 Mapper。 */
@Mapper
public interface BankAccountFreezeMapper extends BaseMapper<BankAccountFreeze> {
}