package com.csb.bank.account.repository;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.csb.bank.account.entity.BankUser;
import com.csb.bank.account.mapper.BankUserMapper;
import org.springframework.stereotype.Repository;

import java.util.Optional;

/** 网银用户仓储。 */
@Repository
public class BankUserRepository extends ServiceImpl<BankUserMapper, BankUser> {

    /** 按登录名取。 */
    public Optional<BankUser> findByUsername(String username) {
        return Optional.ofNullable(getOne(Wrappers.<BankUser>lambdaQuery()
                .eq(BankUser::getUsername, username)));
    }
}