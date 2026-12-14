package com.chaibank.statement.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.chaibank.statement.entity.BankStatement;
import org.apache.ibatis.annotations.Mapper;

/** 对账单 Mapper。 */
@Mapper
public interface BankStatementMapper extends BaseMapper<BankStatement> {
}