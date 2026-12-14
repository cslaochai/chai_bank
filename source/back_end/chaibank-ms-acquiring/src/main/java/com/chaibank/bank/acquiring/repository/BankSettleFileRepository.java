package com.chaibank.acquiring.repository;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.chaibank.acquiring.entity.BankSettleFile;
import com.chaibank.acquiring.mapper.BankSettleFileMapper;
import org.springframework.stereotype.Repository;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

/** 清算文件仓储。 */
@Repository
public class BankSettleFileRepository extends ServiceImpl<BankSettleFileMapper, BankSettleFile> {

    /** 按法人 + 日期 + 币种查，重跑覆盖。 */
    public Optional<BankSettleFile> find(String orgNo, LocalDate bizDate, String currency) {
        return Optional.ofNullable(getOne(Wrappers.<BankSettleFile>lambdaQuery()
                .eq(BankSettleFile::getOrgNo, orgNo)
                .eq(BankSettleFile::getBizDate, bizDate)
                .eq(BankSettleFile::getCurrency, currency)
                .last("limit 1")));
    }

    /** 按文件号查。 */
    public Optional<BankSettleFile> findByNo(String fileNo) {
        return Optional.ofNullable(getOne(Wrappers.<BankSettleFile>lambdaQuery()
                .eq(BankSettleFile::getFileNo, fileNo)));
    }

    /** 列表，新的在前。 */
    public List<BankSettleFile> list(String orgNo, int limit) {
        return list(Wrappers.<BankSettleFile>lambdaQuery()
                .eq(orgNo != null && !orgNo.isBlank(), BankSettleFile::getOrgNo, orgNo)
                .orderByDesc(BankSettleFile::getId)
                .last("limit " + limit));
    }
}