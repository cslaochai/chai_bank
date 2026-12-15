package com.chaibank.loan.repository;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.chaibank.loan.entity.BankCredit;
import com.chaibank.loan.mapper.BankCreditMapper;
import org.springframework.stereotype.Repository;

import java.util.List;

/** 授信额度读写。 */
@Repository
public class BankCreditRepository {

    private final BankCreditMapper mapper;

    public BankCreditRepository(BankCreditMapper mapper) {
        this.mapper = mapper;
    }

    /** 全部（按开立时间倒序）。 */
    public List<BankCredit> list() {
        return mapper.selectList(new LambdaQueryWrapper<BankCredit>()
                .orderByDesc(BankCredit::getCreatedAt));
    }

    /** 按编号。 */
    public BankCredit findByNo(String creditNo) {
        return mapper.selectOne(new LambdaQueryWrapper<BankCredit>()
                .eq(BankCredit::getCreditNo, creditNo));
    }

    /** 可用额度充足且生效中的授信。 */
    public List<BankCredit> listUsable() {
        return mapper.selectList(new LambdaQueryWrapper<BankCredit>()
                .eq(BankCredit::getStatus, "ACTIVE")
                .orderByDesc(BankCredit::getCreatedAt));
    }

    /** 落库。 */
    public void save(BankCredit credit) {
        if (credit.getCreditId() == null) {
            mapper.insert(credit);
        } else {
            mapper.updateById(credit);
        }
    }

    /** 占用/释放额度用。 */
    public void updateUsed(Long creditId, Long usedMinor) {
        BankCredit credit = mapper.selectById(creditId);
        if (credit == null) {
            return;
        }
        credit.setUsedMinor(usedMinor);
        mapper.updateById(credit);
    }
}