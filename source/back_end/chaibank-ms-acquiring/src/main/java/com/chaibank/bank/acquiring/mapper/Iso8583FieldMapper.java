package com.chaibank.acquiring.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.chaibank.acquiring.entity.Iso8583Field;
import org.apache.ibatis.annotations.Mapper;

/** ISO 8583 域字典 Mapper。 */
@Mapper
public interface Iso8583FieldMapper extends BaseMapper<Iso8583Field> {
}