package com.csb.bank.statement.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.csb.bank.statement.entity.BankStatement;
import org.apache.ibatis.annotations.Mapper;

/** 对账单 Mapper。 */
@Mapper
public interface BankStatementMapper extends BaseMapper<BankStatement> {
}