package com.chaibank.acquiring.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.LocalDateTime;

/** 发卡行授权流水：一次授权一行，按 requestId 幂等。 */
@TableName("card_auth")
@Getter
@Setter
@NoArgsConstructor
public class CardAuth {

    /** 主键。 */
    @TableId(type = IdType.ASSIGN_ID)
    private Long id;

    /** 授权流水号（银行生成）。 */
    private String authNo;

    /** 请求方流水，幂等键。 */
    private String requestId;

    /** 卡号掩码。 */
    private String cardNoMasked;

    /** 卡 BIN。 */
    private String cardBin;

    /** 发卡法人：BIN 路由结果，境内 CHB-CN / 境外 CHB-SG。 */
    private String orgNo;

    /** 授权金额（分）。 */
    private Long amountMinor;

    /** 币种。 */
    private String currency;

    /** 商户名称。 */
    private String merchantName;

    /** 商户类别码。 */
    private String mcc;

    /** 受理渠道：ECOM / POS。 */
    private String channel;

    /** 结果：APPROVED / DECLINED / THREE_DS。 */
    private String result;

    /** 应答码：00 / 51 / 05 / 14 / 61 / 91。 */
    private String responseCode;

    /** 应答说明。 */
    private String responseMsg;

    /** 是否要求 3DS 挑战。 */
    private Integer threeDs;

    /** 交易类型：AUTH 直接授权 / PRE_AUTH 预授权 / CAPTURE 请款。 */
    private String authType = "AUTH";

    /** 关联授权号：请款单指向预授权流水。 */
    private String relatedAuthNo;

    /** 已请款金额（分），预授权上累计。 */
    private Long capturedMinor = 0L;

    /** 生命周期：NONE 不涉及 / OPEN 预授权占用中 / PARTIAL 部分请款 / CLOSED 已结清 / VOIDED 已撤销。 */
    private String lifecycle = "NONE";

    /** 报文类型：0100 授权请求 / 0110 授权响应。 */
    private String mti;

    /** ISO 8583 请求报文（十六进制）。 */
    private String isoRequest;

    /** ISO 8583 响应报文（十六进制）。 */
    private String isoResponse;

    /** 创建时间。 */
    private LocalDateTime createdAt;
}