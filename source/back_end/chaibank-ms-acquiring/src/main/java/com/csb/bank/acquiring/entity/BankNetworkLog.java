package com.csb.bank.acquiring.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.LocalDateTime;

/**
 * 网络管理报文日志：0800 回声测试、签约、密钥交换各留一条。
 *
 * <p>链路问题排查时先看这张表：有没有 0810、MAC 有没有验过、来回多少毫秒。
 */
@TableName("bank_network_log")
@Getter
@Setter
@NoArgsConstructor
public class BankNetworkLog {

    /** 主键。 */
    @TableId(type = IdType.ASSIGN_ID)
    private Long id;

    /** 报文类型，0800 / 0810。 */
    private String mti;

    /** 流水号 DE11。 */
    private String stan;

    /** 网络管理码 DE70，如 001301 回声测试。 */
    private String manageCode;

    /** 请求报文十六进制。 */
    private String requestHex;

    /** 响应报文十六进制。 */
    private String responseHex;

    /** 请求携带的 MAC DE64。 */
    private String requestMac;

    /** 银行侧按同一密钥复算的结果是否一致。 */
    private Boolean macValid;

    /** 应答码 DE39。 */
    private String responseCode;

    /** 处理耗时（毫秒）。 */
    private Integer rttMs;

    /** 发生时间。 */
    private LocalDateTime createdAt = LocalDateTime.now();
}