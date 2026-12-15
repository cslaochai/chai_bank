package com.chaibank.account.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.chaibank.account.entity.BankAccount;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Update;

/** 账户 Mapper，动账走原子 SQL，避免读改写丢更新。 */
@Mapper
public interface BankAccountMapper extends BaseMapper<BankAccount> {

    /** 加减余额（delta 为负即扣减），原子执行；冻结户仍可入账，只收不付。 */
    @Update("update bank_account set balance_minor = balance_minor + #{delta}, "
            + "available_minor = available_minor + #{delta}, updated_at = now() "
            + "where account_no = #{accountNo} and status in ('ACTIVE', 'FROZEN')")
    int addBalance(@Param("accountNo") String accountNo, @Param("delta") long delta);

    /** 余额充足才扣减，返回 0 表示可用余额不足或账户不可用。 */
    @Update("update bank_account set balance_minor = balance_minor - #{amount}, "
            + "available_minor = available_minor - #{amount}, updated_at = now() "
            + "where account_no = #{accountNo} and status = 'ACTIVE' and available_minor >= #{amount}")
    int debitIfEnough(@Param("accountNo") String accountNo, @Param("amount") long amount);

    /** 冻结可用余额（余额不动，只减可用），可用不足返回 0。 */
    @Update("update bank_account set available_minor = available_minor - #{amount}, updated_at = now() "
            + "where account_no = #{accountNo} and status = 'ACTIVE' and available_minor >= #{amount}")
    int freeze(@Param("accountNo") String accountNo, @Param("amount") long amount);

    /** 解冻可用余额；不受账户状态限制，冻结中的户也要能解回来。 */
    @Update("update bank_account set available_minor = available_minor + #{amount}, updated_at = now() "
            + "where account_no = #{accountNo} and status <> 'CLOSED'")
    int unfreeze(@Param("accountNo") String accountNo, @Param("amount") long amount);
}