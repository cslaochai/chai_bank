-- 卡 BIN 与卡片账户：授权按真实卡状态、有效期、限额、余额校验
USE `chaibank`;

CREATE TABLE IF NOT EXISTS `bank_card_bin` (
  `id`                    BIGINT       NOT NULL COMMENT '雪花主键',
  `bin`                   VARCHAR(8)   NOT NULL COMMENT '发卡行识别码（前 6 位）',
  `org_no`                VARCHAR(32)  NOT NULL COMMENT '归属法人 CHB-CN / CHB-SG',
  `brand`                 VARCHAR(16)  NOT NULL COMMENT '卡品牌 UNIONPAY / VISA / MASTERCARD',
  `card_type`             VARCHAR(16)  NOT NULL COMMENT '卡类型 DEBIT 借记 / CREDIT 贷记',
  `country`               VARCHAR(4)   NOT NULL COMMENT '发卡国家 CN / SG',
  `single_limit_minor`    BIGINT       NOT NULL DEFAULT 500000 COMMENT '单笔限额（分）',
  `three_ds_threshold_minor` BIGINT    NOT NULL DEFAULT 100000 COMMENT '触发 3DS 的金额下限（分）',
  `status`                VARCHAR(16)  NOT NULL DEFAULT 'ACTIVE',
  `created_at`            DATETIME              DEFAULT NULL,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_bin` (`bin`)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT = '卡 BIN 表';

CREATE TABLE IF NOT EXISTS `bank_card` (
  `id`               BIGINT       NOT NULL COMMENT '雪花主键',
  `card_no_hash`     CHAR(64)     NOT NULL COMMENT '卡号 SHA-256，卡号不落明文',
  `card_no_masked`   VARCHAR(32)  NOT NULL COMMENT '卡号掩码 前6******后4',
  `card_last4`       VARCHAR(4)   NOT NULL COMMENT '卡号后四位',
  `bin`              VARCHAR(8)   NOT NULL COMMENT 'BIN',
  `org_no`           VARCHAR(32)  NOT NULL COMMENT '归属法人',
  `brand`            VARCHAR(16)  NOT NULL COMMENT '卡品牌',
  `card_type`        VARCHAR(16)  NOT NULL COMMENT 'DEBIT / CREDIT',
  `holder_name`      VARCHAR(64)  NOT NULL COMMENT '持卡人',
  `holder_id_no`     VARCHAR(32)           DEFAULT NULL COMMENT '持卡人证件号（脱敏后）',
  `currency`         VARCHAR(8)   NOT NULL COMMENT '卡币种',
  `balance_minor`    BIGINT       NOT NULL DEFAULT 0 COMMENT '借记卡可用余额（分）',
  `credit_limit_minor` BIGINT     NOT NULL DEFAULT 0 COMMENT '贷记卡额度（分）',
  `used_credit_minor` BIGINT      NOT NULL DEFAULT 0 COMMENT '贷记卡已用额度（分）',
  `single_limit_minor` BIGINT     NOT NULL DEFAULT 500000 COMMENT '单笔限额（分）',
  `three_ds_threshold_minor` BIGINT NOT NULL DEFAULT 100000 COMMENT '触发 3DS 金额下限（分）',
  `expiry_month`     INT          NOT NULL COMMENT '有效期月',
  `expiry_year`      INT          NOT NULL COMMENT '有效期年',
  `status`           VARCHAR(16)  NOT NULL COMMENT 'ACTIVE / FROZEN / CLOSED',
  `opened_at`        DATETIME              DEFAULT NULL,
  `created_at`       DATETIME              DEFAULT NULL,
  `updated_at`       DATETIME              DEFAULT NULL,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_card_hash` (`card_no_hash`),
  KEY `idx_card_org` (`org_no`)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT = '卡片账户';

INSERT INTO `bank_card_bin` (`id`, `bin`, `org_no`, `brand`, `card_type`, `country`, `single_limit_minor`, `three_ds_threshold_minor`, `status`, `created_at`)
VALUES
  (1000000000000000101, '424242', 'CHB-CN', 'UNIONPAY', 'DEBIT', 'CN', 500000, 100000, 'ACTIVE', NOW())
ON DUPLICATE KEY UPDATE `org_no` = VALUES(`org_no`);

INSERT INTO `bank_card_bin` (`id`, `bin`, `org_no`, `brand`, `card_type`, `country`, `single_limit_minor`, `three_ds_threshold_minor`, `status`, `created_at`)
VALUES
  (1000000000000000102, '535353', 'CHB-SG', 'VISA', 'DEBIT', 'SG', 500000, 100000, 'ACTIVE', NOW())
ON DUPLICATE KEY UPDATE `org_no` = VALUES(`org_no`);

INSERT INTO `bank_card` (`id`, `card_no_hash`, `card_no_masked`, `card_last4`, `bin`, `org_no`, `brand`, `card_type`, `holder_name`, `holder_id_no`, `currency`, `balance_minor`, `credit_limit_minor`, `used_credit_minor`, `single_limit_minor`, `three_ds_threshold_minor`, `expiry_month`, `expiry_year`, `status`, `opened_at`, `created_at`, `updated_at`)
VALUES
  (1000000000000000201, '477bba133c182267fe5f086924abdc5db71f77bfc27f01f2843f2cdc69d89f05', '424242******4242', '4242', '424242', 'CHB-CN', 'UNIONPAY', 'DEBIT', '张伟', '4301**********1234', 'CNY', 5000000, 0, 0, 500000, 100000, 12, 2030, 'ACTIVE', NOW(), NOW(), NOW()),
  (1000000000000000202, '90527bb5ede8d1ce71c509e361d2f6e55d694a11d221f912ec4db89c717f916c', '424242******0002', '0002', '424242', 'CHB-CN', 'UNIONPAY', 'DEBIT', '李娜', '4301**********5678', 'CNY', 100000, 0, 0, 500000, 100000, 12, 2030, 'ACTIVE', NOW(), NOW(), NOW()),
  (1000000000000000203, '1c8b68a2ea484215f320ac5ce140bac801aad4eb7a6c57475e27cda4c8e9a39f', '424242******0000', '0000', '424242', 'CHB-CN', 'UNIONPAY', 'DEBIT', '王强', '4301**********9012', 'CNY', 300000, 0, 0, 500000, 100000, 12, 2030, 'ACTIVE', NOW(), NOW(), NOW()),
  (1000000000000000204, '8632e146f688078a3ada38374adf252ce8eeb3b8607fb4947de8912fc1a963a8', '424242******0005', '0005', '424242', 'CHB-CN', 'UNIONPAY', 'DEBIT', '赵敏', '4301**********3456', 'CNY', 300000, 0, 0, 500000, 100000, 12, 2030, 'ACTIVE', NOW(), NOW(), NOW()),
  (1000000000000000205, 'cad6315837fef172d854304e4e96720fdda270d3104e9f14d10bdb2a36b2a868', '424242******0091', '0091', '424242', 'CHB-CN', 'UNIONPAY', 'DEBIT', '陈晨', '4301**********7890', 'CNY', 300000, 0, 0, 500000, 100000, 12, 2030, 'ACTIVE', NOW(), NOW(), NOW()),
  (1000000000000000206, 'ddf044a6b77f0d6a8ffbc084df378c65a28e69a958a863fa883be2d45699721d', '424242******0001', '0001', '424242', 'CHB-CN', 'UNIONPAY', 'DEBIT', '周航', '4301**********2468', 'CNY', 2000000, 0, 0, 500000, 100000, 12, 2030, 'ACTIVE', NOW(), NOW(), NOW()),
  (1000000000000000207, 'e0aa6c14895069e6177f276fd27987563ba145b12f5f7a87cefbd152e9b556d0', '535353******5353', '5353', '535353', 'CHB-SG', 'VISA', 'DEBIT', 'Alice Wong', 'S****123A', 'USD', 500000, 0, 0, 500000, 100000, 12, 2030, 'ACTIVE', NOW(), NOW(), NOW()),
  (1000000000000000208, '9a9a734e1d29efdfc4efca3d8349ce5f5c3adf5f78366db3130b8e78797f67a7', '535353******0001', '0001', '535353', 'CHB-SG', 'VISA', 'CREDIT', 'Tan Wei', 'S****456B', 'USD', 0, 1000000, 0, 500000, 100000, 12, 2030, 'ACTIVE', NOW(), NOW(), NOW());