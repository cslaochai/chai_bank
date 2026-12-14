package com.csb.bank.statement.repository;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.csb.bank.statement.mapper.BankReconFileMapper;
import com.csb.bank.statement.entity.BankReconFile;
import org.springframework.stereotype.Repository;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

/** 对账文件仓储。 */
@Repository
public class BankReconFileRepository {

    private final BankReconFileMapper mapper;

    public BankReconFileRepository(BankReconFileMapper mapper) {
        this.mapper = mapper;
    }

    /** 按法人 + 日期查，重跑覆盖用。 */
    public Optional<BankReconFile> findByOrgAndDate(String orgNo, LocalDate bizDate) {
        return Optional.ofNullable(mapper.selectOne(Wrappers.<BankReconFile>lambdaQuery()
                .eq(BankReconFile::getOrgNo, orgNo)
                .eq(BankReconFile::getBizDate, bizDate)
                .last("LIMIT 1")));
    }

    /** 按文件号查。 */
    public Optional<BankReconFile> findByNo(String fileNo) {
        return Optional.ofNullable(mapper.selectOne(Wrappers.<BankReconFile>lambdaQuery()
                .eq(BankReconFile::getFileNo, fileNo)));
    }

    /** 列表，新文件在前。 */
    public List<BankReconFile> list(String orgNo, int limit) {
        return mapper.selectList(Wrappers.<BankReconFile>lambdaQuery()
                .eq(orgNo != null && !orgNo.isBlank(), BankReconFile::getOrgNo, orgNo)
                .orderByDesc(BankReconFile::getId)
                .last("LIMIT " + limit));
    }

    public void save(BankReconFile file) {
        mapper.insert(file);
    }

    public void update(BankReconFile file) {
        mapper.updateById(file);
    }
}