package com.csb.bank.acquiring.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.csb.bank.acquiring.entity.ThreeDsSession;
import org.apache.ibatis.annotations.Mapper;

/** 3DS 会话 Mapper。 */
@Mapper
public interface ThreeDsSessionMapper extends BaseMapper<ThreeDsSession> {
}