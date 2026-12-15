package com.chaibank.acquiring.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.chaibank.acquiring.entity.CardChargeback;
import org.apache.ibatis.annotations.Mapper;

/** 拒付单映射。 */
@Mapper
public interface CardChargebackMapper extends BaseMapper<CardChargeback> {
}