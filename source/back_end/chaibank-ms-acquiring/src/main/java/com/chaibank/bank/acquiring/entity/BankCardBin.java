package com.chaibank.acquiring.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.LocalDateTime;

/**
 * 卡 BIN 表：发卡行的卡段登记，决定归属法人、卡品牌、卡类型与默认限额。
 *
 * <p>授权进来先按前 6 位找 BIN，找不到 BIN 的卡直接按无效卡处理；
 * 单笔限额与 3DS 门槛可以在卡片上覆盖，BIN 只给默认值。
 */
@TableName("bank_card_bin")
@Getter
@Setter
@NoArgsConstructor
public class BankCardBin {

    /** 主键。 */
    @TableId(type = IdType.ASSIGN_ID)
    private Long id;

    /** 卡 BIN，前 6 位。 */
    private String bin;

    /** 归属法人。 */
    private String orgNo;

    /** 卡品牌：UNIONPAY / VISA / MASTERCARD。 */
    private String brand;

    /** 卡类型：DEBIT 借记 / CREDIT 贷记。 */
    private String cardType;

    /** 发卡国家。 */
    private String country;

    /** 默认单笔限额（分）。 */
    private Long singleLimitMinor;

    /** 默认触发 3DS 的金额下限（分）。 */
    private Long threeDsThresholdMinor;

    /** 状态：ACTIVE / SUSPENDED。 */
    private String status;

    /** 创建时间。 */
    private LocalDateTime createdAt;
}