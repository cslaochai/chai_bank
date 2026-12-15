package com.chaibank.acquiring.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.LocalDateTime;

/**
 * ISO 8583 域定义：组包与解析共用的唯一口径。
 *
 * <p>域号、类型、长度都不写在代码里，改字典即改行为，跟卡组织接口规范同步。
 */
@TableName("bank_iso8583_field")
@Getter
@Setter
@NoArgsConstructor
public class Iso8583Field {

    /** 主键。 */
    @TableId(type = IdType.ASSIGN_ID)
    private Long id;

    /** 域号 1-128。 */
    private Integer fieldNo;

    /** 域名称。 */
    private String fieldName;

    /** 数据类型：NUMERIC / FIXED / LLVAR / LLLVAR / BINARY。 */
    private String dataType;

    /** 最大长度。 */
    private Integer maxLen;

    /** 格式说明，如 n..12。 */
    private String formatDesc;

    /** 出现场景：AUTH / SETTLE / NETMGMT / ALL。 */
    private String usageScope;

    /** 本行组包是否必填。 */
    private Integer requiredFlag;

    /** 备注。 */
    private String remark;

    /** 创建时间。 */
    private LocalDateTime createdAt = LocalDateTime.now();
}