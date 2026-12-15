package com.chaibank.acquiring.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.chaibank.acquiring.entity.ChargebackReason;
import org.apache.ibatis.annotations.Mapper;

/** 拒付原因码字典 Mapper。 */
@Mapper
public interface ChargebackReasonMapper extends BaseMapper<ChargebackReason> {
}