package com.chaibank.acquiring.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.LocalDateTime;

/** 3DS2 认证会话：一笔待认证授权一条，挑战通过后回填 ECI 与 CAVV。 */
@TableName("three_ds_session")
@Getter
@Setter
@NoArgsConstructor
public class ThreeDsSession {

    /** 主键。 */
    @TableId(type = IdType.ASSIGN_ID)
    private Long id;

    /** 3DSServerTransID。 */
    private String transId;

    /** 授权流水号。 */
    private String authNo;

    /** 协议版本。 */
    private String messageVersion = "2.2.0";

    /** 设备通道：01 App / 02 Browser / 03 3DS Requestor Initiated。 */
    private String deviceChannel = "02";

    /** 是否走挑战。 */
    private Integer challengeRequired = 0;

    /** AUTHENTICATED / FAILED。 */
    private String challengeResult;

    /** ECI：05 认证通过 / 07 未认证。 */
    private String eci;

    /** CAVV / AAV。 */
    private String cavv;

    /** DS 交易号。 */
    private String dsTransId;

    /** INITIATED / CHALLENGED / AUTHENTICATED / FAILED。 */
    private String status = "INITIATED";

    /** 创建时间。 */
    private LocalDateTime createdAt = LocalDateTime.now();

    /** 完成时间。 */
    private LocalDateTime completedAt;
}