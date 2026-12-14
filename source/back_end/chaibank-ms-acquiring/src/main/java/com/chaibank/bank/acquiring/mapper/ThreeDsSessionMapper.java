package com.chaibank.acquiring.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.chaibank.acquiring.entity.ThreeDsSession;
import org.apache.ibatis.annotations.Mapper;

/** 3DS 会话 Mapper。 */
@Mapper
public interface ThreeDsSessionMapper extends BaseMapper<ThreeDsSession> {
}