package com.chaibank.transfer.remit.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.chaibank.transfer.remit.entity.BankPayee;
import org.apache.ibatis.annotations.Mapper;

/** 收款人簿 Mapper。 */
@Mapper
public interface BankPayeeMapper extends BaseMapper<BankPayee> {
}