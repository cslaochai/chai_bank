package com.chaibank.acquiring.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.chaibank.acquiring.entity.BankSettleFile;
import org.apache.ibatis.annotations.Mapper;

/** 卡组织清算文件 Mapper。 */
@Mapper
public interface BankSettleFileMapper extends BaseMapper<BankSettleFile> {
}