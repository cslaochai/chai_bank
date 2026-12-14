package com.csb.bank.transfer.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.csb.bank.transfer.entity.PayoutOrder;
import org.apache.ibatis.annotations.Mapper;

/** 出款单 Mapper。 */
@Mapper
public interface PayoutOrderMapper extends BaseMapper<PayoutOrder> {
}