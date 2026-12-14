package com.csb.bank.acquiring.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.csb.bank.acquiring.entity.CardAuth;
import org.apache.ibatis.annotations.Mapper;

/** 授权流水 Mapper。 */
@Mapper
public interface CardAuthMapper extends BaseMapper<CardAuth> {
}