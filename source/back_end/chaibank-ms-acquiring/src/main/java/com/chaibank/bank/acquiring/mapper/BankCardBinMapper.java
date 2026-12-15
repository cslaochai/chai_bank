package com.chaibank.acquiring.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.chaibank.acquiring.entity.BankCardBin;
import org.apache.ibatis.annotations.Mapper;

/** 卡 BIN 映射。 */
@Mapper
public interface BankCardBinMapper extends BaseMapper<BankCardBin> {
}