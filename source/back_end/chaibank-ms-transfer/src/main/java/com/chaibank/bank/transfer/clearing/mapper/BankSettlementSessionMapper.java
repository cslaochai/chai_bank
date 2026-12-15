package com.chaibank.transfer.clearing.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.chaibank.transfer.clearing.entity.BankSettlementSession;
import org.apache.ibatis.annotations.Mapper;

/** 清算场次 Mapper。 */
@Mapper
public interface BankSettlementSessionMapper extends BaseMapper<BankSettlementSession> {
}