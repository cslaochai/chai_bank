package com.chaibank.acquiring.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.chaibank.acquiring.entity.CardAuth;
import org.apache.ibatis.annotations.Mapper;

/** 授权流水 Mapper。 */
@Mapper
public interface CardAuthMapper extends BaseMapper<CardAuth> {
}