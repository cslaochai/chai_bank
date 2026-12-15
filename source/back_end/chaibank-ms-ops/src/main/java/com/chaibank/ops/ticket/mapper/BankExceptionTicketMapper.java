package com.chaibank.ops.ticket.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.chaibank.ops.ticket.entity.BankExceptionTicket;
import org.apache.ibatis.annotations.Mapper;

/** 差错工单 Mapper。 */
@Mapper
public interface BankExceptionTicketMapper extends BaseMapper<BankExceptionTicket> {
}