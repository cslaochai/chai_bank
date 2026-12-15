package com.chaibank.transfer.clearing.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.LocalDateTime;

/** 清算成员机构：直接参与者在本行开清算账户，间接参与者经代理行入网。 */
@TableName("bank_participant")
@Getter
@Setter
@NoArgsConstructor
public class BankParticipant {

    /** 主键。 */
    @TableId(type = IdType.ASSIGN_ID)
    private Long id;

    /** 成员机构号。 */
    private String participantNo;

    /** 机构名称。 */
    private String name;

    /** BIC/SWIFT 代码。 */
    private String bic;

    /** 机构类型：BANK / PSP / CLEARING。 */
    private String type;

    /** 国家代码。 */
    private String country;

    /** 清算币种。 */
    private String currency;

    /** 在本行的清算账户。 */
    private String settleAccountNo;

    /** 1 直接参与者 / 0 间接参与者。 */
    private Integer directFlag;

    /** 日间透支额度（分）：可用余额扣成负数时不超此额度，超出即排队。 */
    private Long overdraftLimitMinor;

    /** ACTIVE / SUSPENDED。 */
    private String status;

    /** 创建时间。 */
    private LocalDateTime createdAt;

    /** 更新时间。 */
    private LocalDateTime updatedAt;
}