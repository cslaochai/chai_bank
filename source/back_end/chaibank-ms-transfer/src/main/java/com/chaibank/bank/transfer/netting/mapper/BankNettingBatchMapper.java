package com.chaibank.transfer.netting.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.chaibank.transfer.netting.entity.BankNettingBatch;
import org.apache.ibatis.annotations.Mapper;

/** 轧差批次 Mapper。 */
@Mapper
public interface BankNettingBatchMapper extends BaseMapper<BankNettingBatch> {
}
