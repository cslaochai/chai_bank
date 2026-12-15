package com.chaibank.operator.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.chaibank.operator.entity.BankOperatorAccount;
import org.apache.ibatis.annotations.Mapper;

/** 操作员账户授权 Mapper。 */
@Mapper
public interface BankOperatorAccountMapper extends BaseMapper<BankOperatorAccount> {
}