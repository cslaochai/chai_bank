package com.chaibank.transfer.clearing.repository;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.chaibank.transfer.clearing.entity.BankSigningKey;
import com.chaibank.transfer.clearing.mapper.BankSigningKeyMapper;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

/** 签名密钥存取；按版本号升序，便于看轮换轨迹。 */
@Repository
public class BankSigningKeyRepository extends ServiceImpl<BankSigningKeyMapper, BankSigningKey> {

    /** 全部密钥，新的在前。 */
    public List<BankSigningKey> listAll() {
        return list(new LambdaQueryWrapper<BankSigningKey>()
                .orderByDesc(BankSigningKey::getKeyVersion));
    }

    /** 当前启用的密钥。 */
    public Optional<BankSigningKey> findActive() {
        return Optional.ofNullable(getOne(new LambdaQueryWrapper<BankSigningKey>()
                .eq(BankSigningKey::getStatus, "ACTIVE")
                .orderByDesc(BankSigningKey::getKeyVersion)
                .last("limit 1"), false));
    }

    /** 按版本取。 */
    public Optional<BankSigningKey> findByVersion(int version) {
        return Optional.ofNullable(getOne(new LambdaQueryWrapper<BankSigningKey>()
                .eq(BankSigningKey::getKeyVersion, version)
                .last("limit 1"), false));
    }

    /** 最大版本号，空表返回 0。 */
    public int maxVersion() {
        BankSigningKey top = getOne(new LambdaQueryWrapper<BankSigningKey>()
                .orderByDesc(BankSigningKey::getKeyVersion)
                .last("limit 1"), false);
        return top == null ? 0 : top.getKeyVersion();
    }
}