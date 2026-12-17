package com.chaibank.portal.audit;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.apache.ibatis.annotations.Mapper;

/** 接口调用审计 Mapper。 */
@Mapper
public interface ApiCallLogMapper extends BaseMapper<ApiCallLog> {
}
