package com.chaibank.acquiring.repository;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.chaibank.acquiring.entity.BankCardBin;
import com.chaibank.acquiring.mapper.BankCardBinMapper;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

/** 卡 BIN 仓储。 */
@Repository
public class BankCardBinRepository extends ServiceImpl<BankCardBinMapper, BankCardBin> {

    /** 按 BIN 取卡段。 */
    public Optional<BankCardBin> findByBin(String bin) {
        return Optional.ofNullable(getOne(Wrappers.<BankCardBin>lambdaQuery()
                .eq(BankCardBin::getBin, bin)));
    }

    /** 全部卡段。 */
    public List<BankCardBin> listAll() {
        return list(Wrappers.<BankCardBin>lambdaQuery().orderByAsc(BankCardBin::getBin));
    }
}