package com.chaibank.transfer.batch.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.chaibank.transfer.batch.entity.BankBatchPayment;
import org.apache.ibatis.annotations.Mapper;

/** 批量代发批次 Mapper。 */
@Mapper
public interface BankBatchPaymentMapper extends BaseMapper<BankBatchPayment> {
}