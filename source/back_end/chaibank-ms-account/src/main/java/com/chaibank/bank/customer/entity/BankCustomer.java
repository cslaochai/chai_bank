package com.chaibank.customer.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.LocalDate;
import java.time.LocalDateTime;

/** 客户主档：对公对私一张表，证件号唯一。 */
@TableName("bank_customer")
@Getter
@Setter
@NoArgsConstructor
public class BankCustomer {

    /** 主键。 */
    @TableId(value = "customer_id", type = IdType.ASSIGN_ID)
    private Long customerId;

    /** 客户号。 */
    private String customerNo;

    /** 客户名称。 */
    private String customerName;

    /** 简称。 */
    private String shortName;

    /** 客户类型：ENTERPRISE / INDIVIDUAL。 */
    private String customerType;

    /** 证件类型。 */
    private String certType;

    /** 证件号码。 */
    private String certNo;

    /** 国别。 */
    private String country;

    /** 行业。 */
    private String industry;

    /** 法定代表人。 */
    private String legalPerson;

    /** 联系人。 */
    private String contactName;

    /** 联系电话。 */
    private String contactPhone;

    /** 注册地址。 */
    private String address;

    /** 风险等级：LOW / MEDIUM / HIGH。 */
    private String riskLevel;

    /** KYC 状态。 */
    private String kycStatus;

    /** 尽调有效期至。 */
    private LocalDate kycExpireDate;

    /** 归属法人。 */
    private String orgNo;

    /** 状态：ACTIVE / FROZEN / CLOSED。 */
    private String status;

    /** 建档经办。 */
    private String operator;

    /** 备注。 */
    private String remark;

    /** 建档时间。 */
    private LocalDateTime createdAt;

    /** 更新时间。 */
    private LocalDateTime updatedAt;
}