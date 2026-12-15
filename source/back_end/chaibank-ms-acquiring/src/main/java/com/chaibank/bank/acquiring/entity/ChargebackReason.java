package com.chaibank.acquiring.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.LocalDateTime;

/**
 * 拒付原因码字典：品牌 + 原因码唯一。
 *
 * <p>原因名与答复时限都从这里取，不再写死在代码里；不同品牌同一码的口径可以不同。
 */
@TableName("bank_chargeback_reason")
@Getter
@Setter
@NoArgsConstructor
public class ChargebackReason {

    /** 主键。 */
    @TableId(type = IdType.ASSIGN_ID)
    private Long id;

    /** 卡品牌：UNIONPAY / VISA。 */
    private String brand;

    /** 原因码。 */
    private String code;

    /** 原因名。 */
    private String name;

    /** 适用阶段：FIRST / REPRESENTMENT。 */
    private String stage;

    /** 答复时限（自然日）。 */
    private Integer dueDays;

    /** 是否可申驳。 */
    private Integer representable;

    /** 口径说明。 */
    private String description;

    /** 创建时间。 */
    private LocalDateTime createdAt = LocalDateTime.now();
}