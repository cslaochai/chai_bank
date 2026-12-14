package com.chaibank.transfer.clearing.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.chaibank.transfer.clearing.entity.BankClearingMessage;
import org.apache.ibatis.annotations.Mapper;

/** 跨境清算报文 Mapper。 */
@Mapper
public interface BankClearingMessageMapper extends BaseMapper<BankClearingMessage> {
}
