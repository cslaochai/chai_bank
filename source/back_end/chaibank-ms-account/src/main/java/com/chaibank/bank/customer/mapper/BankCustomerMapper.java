package com.chaibank.customer.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.chaibank.customer.entity.BankCustomer;
import org.apache.ibatis.annotations.Mapper;

/** 客户主档。 */
@Mapper
public interface BankCustomerMapper extends BaseMapper<BankCustomer> {
}