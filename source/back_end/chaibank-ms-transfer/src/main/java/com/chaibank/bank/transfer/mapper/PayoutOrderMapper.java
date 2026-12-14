package com.chaibank.transfer.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.chaibank.transfer.entity.PayoutOrder;
import org.apache.ibatis.annotations.Mapper;

/** 出款单 Mapper。 */
@Mapper
public interface PayoutOrderMapper extends BaseMapper<PayoutOrder> {
}