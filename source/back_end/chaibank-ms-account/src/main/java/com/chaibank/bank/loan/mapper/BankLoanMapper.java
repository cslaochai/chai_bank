package com.chaibank.loan.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.chaibank.loan.entity.BankLoan;
import org.apache.ibatis.annotations.Mapper;

/** 流动资金贷款。 */
@Mapper
public interface BankLoanMapper extends BaseMapper<BankLoan> {
}