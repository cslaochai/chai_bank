package com.chaibank.deposit.repository;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.chaibank.deposit.entity.BankDepositRate;
import com.chaibank.deposit.mapper.BankDepositRateMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Repository;

import java.util.List;

/** 存款利率档仓储。 */
@Repository
@RequiredArgsConstructor
public class BankDepositRateRepository {

    private final BankDepositRateMapper mapper;

    /** 在售档位，按期限升序。 */
    public List<BankDepositRate> listEnabled() {
        return mapper.selectList(Wrappers.<BankDepositRate>lambdaQuery()
                .eq(BankDepositRate::getEnabled, 1)
                .orderByAsc(BankDepositRate::getTermMonths));
    }

    /** 全部档位（含停售），按期限升序。 */
    public List<BankDepositRate> listAll() {
        return mapper.selectList(Wrappers.<BankDepositRate>lambdaQuery()
                .orderByAsc(BankDepositRate::getTermMonths));
    }

    /** 按期限取档位，没有返回 null。 */
    public BankDepositRate byTerm(int termMonths) {
        return mapper.selectOne(Wrappers.<BankDepositRate>lambdaQuery()
                .eq(BankDepositRate::getTermMonths, termMonths)
                .last("LIMIT 1"));
    }

    /** 改利率或起存额。 */
    public void update(BankDepositRate rate) {
        mapper.updateById(rate);
    }
}