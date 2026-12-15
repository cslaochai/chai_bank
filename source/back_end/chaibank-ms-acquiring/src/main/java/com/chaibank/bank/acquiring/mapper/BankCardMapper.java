package com.chaibank.acquiring.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.chaibank.acquiring.entity.BankCard;
import com.chaibank.acquiring.entity.BankCardBin;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Update;

/** 卡片与 BIN 映射，含余额/已用额度的原子增减。 */
@Mapper
public interface BankCardMapper extends BaseMapper<BankCard> {

    /**
     * 借记卡扣余额，余额不足或卡不可用返回 0。
     *
     * @param cardNoHash 卡号哈希
     * @param amount     金额（分）
     * @return 影响行数
     */
    @Update("update bank_card set balance_minor = balance_minor - #{amount}, updated_at = now() "
            + "where card_no_hash = #{cardNoHash} and status = 'ACTIVE' and balance_minor >= #{amount}")
    int debitBalance(@Param("cardNoHash") String cardNoHash, @Param("amount") long amount);

    /**
     * 借记卡退回余额（撤销、退货用）。
     *
     * @param cardNoHash 卡号哈希
     * @param amount     金额（分）
     * @return 影响行数
     */
    @Update("update bank_card set balance_minor = balance_minor + #{amount}, updated_at = now() "
            + "where card_no_hash = #{cardNoHash}")
    int creditBalance(@Param("cardNoHash") String cardNoHash, @Param("amount") long amount);

    /**
     * 贷记卡占用额度：额度减已用不小于本次金额才允许。
     *
     * @param cardNoHash 卡号哈希
     * @param amount     金额（分）
     * @return 影响行数
     */
    @Update("update bank_card set used_credit_minor = used_credit_minor + #{amount}, updated_at = now() "
            + "where card_no_hash = #{cardNoHash} and status = 'ACTIVE' "
            + "and credit_limit_minor - used_credit_minor >= #{amount}")
    int useCredit(@Param("cardNoHash") String cardNoHash, @Param("amount") long amount);
}