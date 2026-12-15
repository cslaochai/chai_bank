package com.chaibank.transfer.clearing.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.chaibank.transfer.clearing.entity.BankClearingQueue;
import org.apache.ibatis.annotations.Mapper;

/** 清算排队映射。 */
@Mapper
public interface BankClearingQueueMapper extends BaseMapper<BankClearingQueue> {
}