-- ChaiBank 双法人扩展：境内（CHB-CN）/ 境外（CHB-SG）两套发卡行共用一套系统
-- 执行一次即可；重复执行时 ALTER 会报列已存在，可忽略该报错

CREATE TABLE IF NOT EXISTS bank_org (
  id                BIGINT       NOT NULL COMMENT '主键',
  org_no            VARCHAR(32)  NOT NULL COMMENT '机构号 CHB-CN / CHB-SG',
  org_name          VARCHAR(64)  NOT NULL COMMENT '机构名称',
  region            VARCHAR(16)  NOT NULL COMMENT 'DOMESTIC 境内 / OVERSEAS 境外',
  country           VARCHAR(8)   NOT NULL COMMENT '国家代码',
  bic               VARCHAR(16)  DEFAULT NULL COMMENT '银行识别码',
  base_currency     VARCHAR(8)   NOT NULL COMMENT '记账本位币',
  bin_prefix        VARCHAR(8)   DEFAULT NULL COMMENT '发卡 BIN 段',
  settle_account_no VARCHAR(32)  DEFAULT NULL COMMENT '清算主账户',
  status            VARCHAR(16)  NOT NULL DEFAULT 'ACTIVE' COMMENT 'ACTIVE / SUSPENDED',
  created_at        DATETIME     DEFAULT NULL,
  PRIMARY KEY (id),
  UNIQUE KEY uk_org_no (org_no)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='银行法人（境内/境外双发卡行）';

-- 账户归属法人；历史数据默认为境内行
ALTER TABLE bank_account
  ADD COLUMN org_no VARCHAR(32) NOT NULL DEFAULT 'CHB-CN' COMMENT '所属法人' AFTER account_name;

-- 授权流水记录发卡法人（BIN 路由结果）
ALTER TABLE card_auth
  ADD COLUMN org_no VARCHAR(32) DEFAULT NULL COMMENT '发卡法人' AFTER card_bin;

-- 出款单记录出款法人（取自付款账户）
ALTER TABLE payout_order
  ADD COLUMN org_no VARCHAR(32) DEFAULT NULL COMMENT '出款法人' AFTER payer_account_no;