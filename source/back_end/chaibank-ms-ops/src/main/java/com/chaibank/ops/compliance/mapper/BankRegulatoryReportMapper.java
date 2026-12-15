package com.chaibank.ops.compliance.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.chaibank.ops.compliance.entity.BankRegulatoryReport;
import org.apache.ibatis.annotations.Mapper;

/** 监管报送映射。 */
@Mapper
public interface BankRegulatoryReportMapper extends BaseMapper<BankRegulatoryReport> {
}