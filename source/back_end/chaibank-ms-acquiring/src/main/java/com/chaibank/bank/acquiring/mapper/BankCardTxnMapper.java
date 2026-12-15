package com.chaibank.acquiring.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.chaibank.acquiring.entity.BankCardTxn;
import org.apache.ibatis.annotations.Mapper;

/** 卡交易流水 Mapper。 */
@Mapper
public interface BankCardTxnMapper extends BaseMapper<BankCardTxn> {
}