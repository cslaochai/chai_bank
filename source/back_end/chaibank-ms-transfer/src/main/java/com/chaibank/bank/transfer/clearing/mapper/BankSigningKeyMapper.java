package com.chaibank.transfer.clearing.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.chaibank.transfer.clearing.entity.BankSigningKey;
import org.apache.ibatis.annotations.Mapper;

/** 签名密钥映射。 */
@Mapper
public interface BankSigningKeyMapper extends BaseMapper<BankSigningKey> {
}