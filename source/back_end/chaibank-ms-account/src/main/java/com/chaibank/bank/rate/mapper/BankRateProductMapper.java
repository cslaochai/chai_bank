package com.chaibank.rate.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.chaibank.rate.entity.BankRateProduct;
import org.apache.ibatis.annotations.Mapper;

/** 利率档位表。 */
@Mapper
public interface BankRateProductMapper extends BaseMapper<BankRateProduct> {
}