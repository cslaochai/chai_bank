package com.chaibank.account.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.chaibank.account.entity.BankTxn;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Select;

/** 流水 Mapper，附两个聚合查询供总览与对账单使用。 */
@Mapper
public interface BankTxnMapper extends BaseMapper<BankTxn> {

    /** 指定日期的收入合计（分）；期初结转不算当日收入。 */
    @Select("select coalesce(sum(amount_minor),0) from bank_txn where account_no = #{accountNo} "
            + "and direction = 'CREDIT' and biz_type <> 'OPENING' and date(occurred_at) = #{date}")
    long sumCredit(String accountNo, String date);

    /** 指定日期的支出合计（分）。 */
    @Select("select coalesce(sum(amount_minor),0) from bank_txn where account_no = #{accountNo} "
            + "and direction = 'DEBIT' and biz_type <> 'OPENING' and date(occurred_at) = #{date}")
    long sumDebit(String accountNo, String date);

    /** 指定日期的动账笔数。 */
    @Select("select count(*) from bank_txn where account_no = #{accountNo} and date(occurred_at) = #{date}")
    long countOfDay(String accountNo, String date);
}