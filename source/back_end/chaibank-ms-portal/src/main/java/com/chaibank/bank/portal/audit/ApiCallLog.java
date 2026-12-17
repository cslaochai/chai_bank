package com.chaibank.portal.audit;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.LocalDateTime;

/**
 * 机机接口调用审计：每次 /api/bank/** 请求一条，含被拒的。
 *
 * <p>只留请求体摘要（SHA-256），不留报文原文，避免密钥、账号这些明细落库。
 */
@TableName("api_call_log")
@Getter
@Setter
@NoArgsConstructor
public class ApiCallLog {

    /** 主键。 */
    @TableId(type = IdType.ASSIGN_ID)
    private Long id;

    /** 合作方编码，未签名调用为空。 */
    private String partnerCode;

    /** 密钥标识。 */
    private String keyId;

    /** 客户端证书序列号，未带证书为空。 */
    private String certSerial;

    /** HTTP 方法。 */
    private String method;

    /** 路径含 query。 */
    private String path;

    /** 调用方 IP。 */
    private String ip;

    /** HTTP 状态码。 */
    private Integer statusCode;

    /** PASS / REJECT / UNSIGNED。 */
    private String result;

    /** 拒绝原因。 */
    private String reason;

    /** 耗时毫秒。 */
    private Integer tookMs;

    /** 请求体摘要。 */
    private String bodyDigest;

    /** 调用时间。 */
    private LocalDateTime occurredAt;
}
