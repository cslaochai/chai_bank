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

    /** 按法人 + 日期 + 币种查当前有效版本（重跑覆盖）。 */
    public Optional<BankSettleFile> find(String orgNo, LocalDate bizDate, String currency) {
        return Optional.ofNullable(getOne(Wrappers.<BankSettleFile>lambdaQuery()
                .eq(BankSettleFile::getOrgNo, orgNo)
                .eq(BankSettleFile::getBizDate, bizDate)
                .eq(BankSettleFile::getCurrency, currency)
                .orderByDesc(BankSettleFile::getRevision)
                .last("limit 1")));
    }

    /** 按文件号查。 */
    public Optional<BankSettleFile> findByNo(String fileNo) {
        return Optional.ofNullable(getOne(Wrappers.<BankSettleFile>lambdaQuery()
                .eq(BankSettleFile::getFileNo, fileNo)));
    }

    /** 同法人同日同币种的全部版本，新的在前。 */
    public List<BankSettleFile> listByKey(String orgNo, LocalDate bizDate, String currency) {
        return list(Wrappers.<BankSettleFile>lambdaQuery()
                .eq(BankSettleFile::getOrgNo, orgNo)
                .eq(BankSettleFile::getBizDate, bizDate)
                .eq(BankSettleFile::getCurrency, currency)
                .orderByDesc(BankSettleFile::getRevision));
    }

    /** 同法人同日同币种当前最大版本号，没有则为 0。 */
    public int maxRevision(String orgNo, LocalDate bizDate, String currency) {
        return listByKey(orgNo, bizDate, currency).stream()
                .map(f -> f.getRevision() == null ? 1 : f.getRevision())
                .max(Integer::compareTo)
                .orElse(0);
    }

    /** 列表，新的在前。 */
    public List<BankSettleFile> list(String orgNo, int limit) {
        return list(Wrappers.<BankSettleFile>lambdaQuery()
                .eq(orgNo != null && !orgNo.isBlank(), BankSettleFile::getOrgNo, orgNo)
                .orderByDesc(BankSettleFile::getId)
                .last("limit " + limit));
    }
}