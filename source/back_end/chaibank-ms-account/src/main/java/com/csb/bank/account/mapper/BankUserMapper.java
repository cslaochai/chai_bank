package com.csb.bank.account.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.csb.bank.account.entity.BankUser;
import org.apache.ibatis.annotations.Mapper;

/** 网银用户 Mapper。 */
@Mapper
public interface BankUserMapper extends BaseMapper<BankUser> {
}