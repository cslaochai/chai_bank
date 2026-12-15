-- 账户利率档位与协议：档位是产品口径，协议是账户口径，计息优先取协议
CREATE TABLE bank_rate_product (
    id                 BIGINT       NOT NULL COMMENT '雪花主键',
    product_code       VARCHAR(24)  NOT NULL COMMENT '档位代码',
    product_name       VARCHAR(60)  NOT NULL COMMENT '档位名称',
    account_type       VARCHAR(24)  NULL COMMENT '适用账户类型，NULL 为不限',
    currency           VARCHAR(3)   NULL COMMENT '币种，NULL 为不限',
    annual_rate        DECIMAL(8,4) NOT NULL COMMENT '年化利率（%）',
    min_balance_minor  BIGINT       NOT NULL DEFAULT 0 COMMENT '起存金额（分）',
    status             VARCHAR(16)  NOT NULL COMMENT '状态：ACTIVE 生效 / CLOSED 停用',
    operator           VARCHAR(64)  NULL COMMENT '维护人',
    remark             VARCHAR(200) NULL COMMENT '备注',
    created_at         DATETIME(6)  NOT NULL,
    updated_at         DATETIME(6)  NULL,
    PRIMARY KEY (id),
    UNIQUE KEY uk_rate_product_code (product_code)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT = '存款利率档位';

CREATE TABLE bank_account_rate (
    id             BIGINT       NOT NULL COMMENT '雪花主键',
    agreement_no   VARCHAR(32)  NOT NULL COMMENT '协议编号',
    account_no     VARCHAR(32)  NOT NULL COMMENT '账号',
    product_code   VARCHAR(24)  NOT NULL COMMENT '利率档位代码',
    annual_rate    DECIMAL(8,4) NOT NULL COMMENT '签约年化利率（%），存签约时的快照',
    effective_from DATE         NOT NULL COMMENT '生效日',
    effective_to   DATE         NULL COMMENT '失效日，NULL 为长期有效',
    status         VARCHAR(16)  NOT NULL COMMENT '状态：ACTIVE 生效 / CLOSED 终止',
    operator       VARCHAR(64)  NULL COMMENT '经办人',
    remark         VARCHAR(200) NULL COMMENT '备注',
    created_at     DATETIME(6)  NOT NULL,
    updated_at     DATETIME(6)  NULL,
    PRIMARY KEY (id),
    UNIQUE KEY uk_account_rate_no (agreement_no),
    KEY idx_account_rate_account (account_no, status),
    KEY idx_account_rate_product (product_code)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT = '账户利率协议';

-- 三个档位：标准活期、大额活期、备付金优惠
INSERT INTO bank_rate_product (id, product_code, product_name, account_type, currency, annual_rate, min_balance_minor, status, operator, remark, created_at)
VALUES (1900000000000000001, 'RP_DEMAND_STD', '标准活期', NULL, NULL, 0.3500, 0, 'ACTIVE', 'admin', '默认档位，与币种挂牌同价', NOW(6)),
       (1900000000000000002, 'RP_DEMAND_LARGE', '大额活期', 'CORPORATE_SETTLE', NULL, 1.5500, 100000000, 'ACTIVE', 'admin', '日均余额 100 万元以上', NOW(6)),
       (1900000000000000003, 'RP_PIA_PREF', '备付金优惠', 'PIA_CNY', 'CNY', 1.9800, 0, 'ACTIVE', 'admin', '人民币备付金专享', NOW(6));