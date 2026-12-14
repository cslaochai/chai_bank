package com.chaibank.org.repository;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.chaibank.org.entity.BankOrg;
import com.chaibank.org.mapper.BankOrgMapper;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

/** 法人仓储。 */
@Repository
public class BankOrgRepository extends ServiceImpl<BankOrgMapper, BankOrg> {

    /** 按机构号查。 */
    public Optional<BankOrg> findByOrgNo(String orgNo) {
        return Optional.ofNullable(getOne(Wrappers.<BankOrg>lambdaQuery().eq(BankOrg::getOrgNo, orgNo)));
    }

    /** 全部法人，境内在前。 */
    public List<BankOrg> listAll() {
        return list(Wrappers.<BankOrg>lambdaQuery().orderByAsc(BankOrg::getRegion).orderByAsc(BankOrg::getOrgNo));
    }

    /** 取一个启用中的法人，用于兜底。 */
    public Optional<BankOrg> firstActive() {
        return Optional.ofNullable(getOne(Wrappers.<BankOrg>lambdaQuery()
                .eq(BankOrg::getStatus, "ACTIVE").orderByAsc(BankOrg::getOrgNo).last("limit 1")));
    }
}