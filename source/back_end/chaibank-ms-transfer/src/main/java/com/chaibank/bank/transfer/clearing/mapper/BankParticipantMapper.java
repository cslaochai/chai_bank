package com.chaibank.transfer.clearing.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.chaibank.transfer.clearing.entity.BankParticipant;
import org.apache.ibatis.annotations.Mapper;

/** 清算成员机构 Mapper。 */
@Mapper
public interface BankParticipantMapper extends BaseMapper<BankParticipant> {
}
