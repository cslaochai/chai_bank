package com.csb.bank.transfer.netting.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.csb.bank.transfer.netting.entity.BankNettingItem;
import org.apache.ibatis.annotations.Mapper;

/** 轧差净额明细 Mapper。 */
@Mapper
public interface BankNettingItemMapper extends BaseMapper<BankNettingItem> {
}
