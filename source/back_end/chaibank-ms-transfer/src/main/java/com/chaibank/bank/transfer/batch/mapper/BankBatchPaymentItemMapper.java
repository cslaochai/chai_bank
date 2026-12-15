package com.chaibank.transfer.batch.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.chaibank.transfer.batch.entity.BankBatchPaymentItem;
import org.apache.ibatis.annotations.Mapper;

/** 批量代发明细 Mapper。 */
@Mapper
public interface BankBatchPaymentItemMapper extends BaseMapper<BankBatchPaymentItem> {
}