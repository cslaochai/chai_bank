package com.chaibank.interest.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.chaibank.interest.entity.BankInterestAccrual;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.List;
import java.util.Map;

/** 活期计提 Mapper。 */
@Mapper
public interface BankInterestAccrualMapper extends BaseMapper<BankInterestAccrual> {

    /** 按账号汇总待结息，只算已计提未入账的部分。 */
    @Select("select account_no as accountNo, currency, sum(interest_minor) as pendingMinor, count(*) as days, "
            + "max(annual_rate) as annualRate "
            + "from bank_interest_accrual where status = 'ACCRUED' group by account_no, currency")
    List<Map<String, Object>> sumPending();
}
