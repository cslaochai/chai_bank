package com.chaibank.account.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.chaibank.account.entity.BankUser;
import org.apache.ibatis.annotations.Mapper;

/** 网银用户 Mapper。 */
@Mapper
public interface BankUserMapper extends BaseMapper<BankUser> {
}