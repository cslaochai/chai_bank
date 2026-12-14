-- 跨境清算（pacs.008 / pacs.002 / camt.056 报文层）与成员机构多边净额轧差

CREATE TABLE IF NOT EXISTS `bank_participant` (
  `id` BIGINT NOT NULL COMMENT '主键（雪花）',
  `participant_no` VARCHAR(32) NOT NULL COMMENT '成员机构号',
  `name` VARCHAR(64) NOT NULL COMMENT '机构名称',
  `bic` VARCHAR(16) DEFAULT NULL COMMENT 'BIC/SWIFT 代码',
  `type` VARCHAR(16) DEFAULT 'BANK' COMMENT 'BANK 银行 / PSP 支付机构 / CLEARING 清算机构',
  `country` VARCHAR(8) DEFAULT NULL COMMENT '国家代码',
  `currency` VARCHAR(8) DEFAULT NULL COMMENT '清算币种',
  `settle_account_no` VARCHAR(32) DEFAULT NULL COMMENT '在本行的清算账户',
  `direct_flag` TINYINT DEFAULT 1 COMMENT '1 直接参与者 / 0 间接参与者',
  `status` VARCHAR(16) DEFAULT 'ACTIVE' COMMENT 'ACTIVE / SUSPENDED',
  `created_at` DATETIME DEFAULT NULL,
  `updated_at` DATETIME DEFAULT NULL,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_participant_no` (`participant_no`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='清算成员机构';

CREATE TABLE IF NOT EXISTS `bank_clearing_message` (
  `id` BIGINT NOT NULL COMMENT '主键（雪花）',
  `msg_id` VARCHAR(48) NOT NULL COMMENT '报文标识号',
  `biz_msg_id` VARCHAR(48) DEFAULT NULL COMMENT '业务标识号（端到端）',
  `msg_type` VARCHAR(16) NOT NULL COMMENT 'pacs.008 客户汇款 / pacs.002 支付状态 / camt.056 退汇申请',
  `sender_no` VARCHAR(32) DEFAULT NULL COMMENT '发起成员机构号',
  `sender_bic` VARCHAR(16) DEFAULT NULL,
  `receiver_no` VARCHAR(32) DEFAULT NULL COMMENT '接收成员机构号',
  `receiver_bic` VARCHAR(16) DEFAULT NULL,
  `amount_minor` BIGINT DEFAULT NULL COMMENT '金额（分）',
  `currency` VARCHAR(8) DEFAULT NULL,
  `debtor_name` VARCHAR(64) DEFAULT NULL COMMENT '付款人',
  `debtor_account` VARCHAR(32) DEFAULT NULL,
  `creditor_name` VARCHAR(64) DEFAULT NULL COMMENT '收款人',
  `creditor_account` VARCHAR(32) DEFAULT NULL,
  `value_date` DATE DEFAULT NULL COMMENT '起息日',
  `charge_bearer` VARCHAR(8) DEFAULT 'SLEV' COMMENT '费用承担方式',
  `status` VARCHAR(16) DEFAULT NULL COMMENT 'PDNG 处理中 / ACSC 已清算 / RJCT 已拒绝',
  `ref_msg_id` VARCHAR(48) DEFAULT NULL COMMENT '关联的原报文',
  `reject_code` VARCHAR(16) DEFAULT NULL COMMENT '拒绝/退汇原因码',
  `reject_reason` VARCHAR(128) DEFAULT NULL,
  `payload` MEDIUMTEXT COMMENT '报文全文（ISO 20022 XML）',
  `mac` VARCHAR(32) DEFAULT NULL COMMENT '报文鉴别码',
  `created_at` DATETIME DEFAULT NULL,
  `updated_at` DATETIME DEFAULT NULL,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_msg_id` (`msg_id`),
  KEY `idx_date_ccy` (`value_date`,`currency`),
  KEY `idx_ref` (`ref_msg_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='跨境清算报文';

CREATE TABLE IF NOT EXISTS `bank_netting_batch` (
  `id` BIGINT NOT NULL COMMENT '主键（雪花）',
  `batch_no` VARCHAR(48) NOT NULL COMMENT '轧差批次号',
  `biz_date` DATE NOT NULL COMMENT '清算日',
  `currency` VARCHAR(8) NOT NULL,
  `participant_count` INT DEFAULT 0 COMMENT '参与机构数',
  `txn_count` INT DEFAULT 0 COMMENT '纳入笔数',
  `gross_credit_minor` BIGINT DEFAULT 0 COMMENT '贷记总额（分）',
  `gross_debit_minor` BIGINT DEFAULT 0 COMMENT '借记总额（分）',
  `net_amount_minor` BIGINT DEFAULT 0 COMMENT '净额绝对值合计（分）',
  `status` VARCHAR(16) DEFAULT 'CALCULATED' COMMENT 'CALCULATED 已轧差 / SETTLED 已结算',
  `created_at` DATETIME DEFAULT NULL,
  `settled_at` DATETIME DEFAULT NULL,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_batch_no` (`batch_no`),
  KEY `idx_biz` (`biz_date`,`currency`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='多边净额轧差批次';

CREATE TABLE IF NOT EXISTS `bank_netting_item` (
  `id` BIGINT NOT NULL COMMENT '主键（雪花）',
  `batch_no` VARCHAR(48) NOT NULL COMMENT '轧差批次号',
  `participant_no` VARCHAR(32) NOT NULL,
  `participant_name` VARCHAR(64) DEFAULT NULL,
  `currency` VARCHAR(8) DEFAULT NULL,
  `credit_minor` BIGINT DEFAULT 0 COMMENT '应收（分）',
  `debit_minor` BIGINT DEFAULT 0 COMMENT '应付（分）',
  `net_minor` BIGINT DEFAULT 0 COMMENT '净额（分，正为收负为付）',
  `direction` VARCHAR(8) DEFAULT NULL COMMENT 'RECEIVE 净收 / PAY 净付 / FLAT 平',
  `settle_account_no` VARCHAR(32) DEFAULT NULL COMMENT '清算账户',
  `status` VARCHAR(16) DEFAULT 'PENDING' COMMENT 'PENDING / SETTLED',
  `created_at` DATETIME DEFAULT NULL,
  PRIMARY KEY (`id`),
  KEY `idx_batch` (`batch_no`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='轧差成员净额明细';

-- 成员机构种子：本行、ChaiPay、两家境内代理行、两家境外代理行
INSERT IGNORE INTO `bank_participant` (`id`,`participant_no`,`name`,`bic`,`type`,`country`,`currency`,`settle_account_no`,`direct_flag`,`status`,`created_at`,`updated_at`) VALUES
 (1900000000000000001,'CHAI_CN','ChaiBank 境内法人','CHAICNSX','BANK','CN','CNY','6217000000000003',1,'ACTIVE',NOW(),NOW()),
 (1900000000000000002,'CHAI_OS','ChaiBank 境外法人','CHAIUS33','BANK','US','USD','6217000000000006',1,'ACTIVE',NOW(),NOW()),
 (1900000000000000003,'PAY_CP01','ChaiPay 跨境收单','CHPYCNSX','PSP','CN','CNY','6217000000000001',1,'ACTIVE',NOW(),NOW()),
 (1900000000000000004,'BK_ICBC','工商银行上海分行','ICBKCNSH','BANK','CN','CNY',NULL,1,'ACTIVE',NOW(),NOW()),
 (1900000000000000005,'BK_CITI','Citibank N.A.','CITIUS33','BANK','US','USD',NULL,1,'ACTIVE',NOW(),NOW()),
 (1900000000000000006,'BK_HSBC','HSBC Hong Kong','HSBCHKHH','BANK','HK','USD',NULL,0,'ACTIVE',NOW(),NOW());