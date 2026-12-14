package com.csb.bank.org.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.LocalDateTime;

/**
 * 银行法人（机构）：境内 / 境外两套发卡行共用一套系统，按本表区分。
 *
 * <p>同一套代码里既当境内发卡行，又当境外发卡行；卡走哪一家由 BIN 段决定，
 * 账户挂哪一家由 org_no 决定。法人之间资金互不串用。
 */
@TableName("bank_org")
@Getter
@Setter
@NoArgsConstructor
public class BankOrg {

    /** 主键。 */
    @TableId(type = IdType.ASSIGN_ID)
    private Long id;

    /** 机构号：CSB-CN / CSB-SG。 */
    private String orgNo;

    /** 机构名称。 */
    private String orgName;

    /** 区域：DOMESTIC 境内 / OVERSEAS 境外。 */
    private String region;

    /** 国家代码。 */
    private String country;

    /** 银行识别码。 */
    private String bic;

    /** 记账本位币。 */
    private String baseCurrency;

    /** 发卡 BIN 段（前 6 位）。 */
    private String binPrefix;

    /** 清算主账户（该法人对外收付的备付金户）。 */
    private String settleAccountNo;

    /** 状态：ACTIVE / SUSPENDED。 */
    private String status;

    /** 创建时间。 */
    private LocalDateTime createdAt;
}