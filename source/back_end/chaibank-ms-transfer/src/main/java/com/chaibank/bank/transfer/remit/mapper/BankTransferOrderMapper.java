package com.chaibank.transfer.remit.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.chaibank.transfer.remit.entity.BankTransferOrder;
import org.apache.ibatis.annotations.Mapper;

/** 转账指令 Mapper。 */
@Mapper
public interface BankTransferOrderMapper extends BaseMapper<BankTransferOrder> {
}