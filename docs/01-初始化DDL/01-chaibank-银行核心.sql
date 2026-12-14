-- ============================================================
-- ChaiBank 银行侧核心库（供 ChaiPay 联调：备付金户、出款、对账单、发卡行授权）
-- 与 chaipay 库同实例、独立 schema，互不写对方表
-- ============================================================

CREATE TABLE IF NOT EXISTS `bank_account` (
  `id` bigint NOT NULL COMMENT '主键（雪花）',
  `account_no` varchar(32) NOT NULL COMMENT '账号',
  `account_name` varchar(120) NOT NULL COMMENT '户名',
  `account_type` varchar(24) NOT NULL COMMENT '类型：PIA_CNY 人民币备付金/PIA_FX 外汇备付金/SETTLE_POOL 结算资金池/OPERATING 营运户/MERCHANT_SETTLE 商户结算户',
  `currency` varchar(3) NOT NULL COMMENT '币种',
  `balance_minor` bigint NOT NULL DEFAULT 0 COMMENT '账面余额（分）',
  `available_minor` bigint NOT NULL DEFAULT 0 COMMENT '可用余额（分）',
  `status` varchar(16) NOT NULL DEFAULT 'ACTIVE' COMMENT '状态：ACTIVE/FROZEN/CLOSED',
  `owner_ref` varchar(40) DEFAULT NULL COMMENT '归属方：平台主体号或商户号',
  `opened_at` datetime(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) COMMENT '开户时间',
  `created_at` datetime(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
  `updated_at` datetime(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_bank_account_no` (`account_no`),
  KEY `idx_bank_account_owner` (`owner_ref`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='银行账户';

CREATE TABLE IF NOT EXISTS `bank_txn` (
  `id` bigint NOT NULL COMMENT '主键（雪花）',
  `txn_no` varchar(40) NOT NULL COMMENT '流水号',
  `account_no` varchar(32) NOT NULL COMMENT '账号',
  `direction` varchar(8) NOT NULL COMMENT '方向：CREDIT 入账/DEBIT 出账',
  `amount_minor` bigint NOT NULL COMMENT '发生额（分，正数）',
  `balance_after_minor` bigint NOT NULL COMMENT '记账后余额（分）',
  `currency` varchar(3) NOT NULL COMMENT '币种',
  `biz_type` varchar(24) NOT NULL COMMENT '业务类型：ACQUIRING_SETTLE 收单清算入账/PAYOUT 出款/PAYOUT_RETURN 退汇/TRANSFER 内部划转/FEE 手续费/DEPOSIT 柜面入金',
  `counterparty_name` varchar(120) DEFAULT NULL COMMENT '对方户名',
  `counterparty_account` varchar(32) DEFAULT NULL COMMENT '对方账号',
  `ref_no` varchar(40) DEFAULT NULL COMMENT '关联业务号（出款单号/清算批次号）',
  `remark` varchar(200) DEFAULT NULL COMMENT '摘要',
  `occurred_at` datetime(6) NOT NULL COMMENT '发生时间',
  `created_at` datetime(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_bank_txn_no` (`txn_no`),
  KEY `idx_bank_txn_account_time` (`account_no`, `occurred_at`),
  KEY `idx_bank_txn_ref` (`ref_no`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='账户流水';

CREATE TABLE IF NOT EXISTS `payout_order` (
  `id` bigint NOT NULL COMMENT '主键（雪花）',
  `payout_no` varchar(40) NOT NULL COMMENT '出款指令号（付款方生成）',
  `payer_account_no` varchar(32) NOT NULL COMMENT '付款账号',
  `payee_name` varchar(120) NOT NULL COMMENT '收款户名',
  `payee_account_no` varchar(32) NOT NULL COMMENT '收款账号',
  `payee_bank` varchar(120) NOT NULL COMMENT '收款开户行',
  `amount_minor` bigint NOT NULL COMMENT '金额（分）',
  `currency` varchar(3) NOT NULL COMMENT '币种',
  `status` varchar(16) NOT NULL COMMENT '状态：ACCEPTED 已受理/PROCESSING 处理中/SUCCESS 已到账/RETURNED 已退汇',
  `receipt_no` varchar(40) DEFAULT NULL COMMENT '银行回执号',
  `fail_code` varchar(16) DEFAULT NULL COMMENT '失败码',
  `fail_reason` varchar(200) DEFAULT NULL COMMENT '失败原因',
  `submitted_at` datetime(6) NOT NULL COMMENT '受理时间',
  `completed_at` datetime(6) DEFAULT NULL COMMENT '终态时间',
  `created_at` datetime(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
  `updated_at` datetime(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_payout_order_no` (`payout_no`),
  KEY `idx_payout_order_status` (`status`),
  KEY `idx_payout_order_payer` (`payer_account_no`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='出款指令';

CREATE TABLE IF NOT EXISTS `bank_statement` (
  `id` bigint NOT NULL COMMENT '主键（雪花）',
  `statement_no` varchar(40) NOT NULL COMMENT '对账单号',
  `account_no` varchar(32) NOT NULL COMMENT '账号',
  `statement_date` date NOT NULL COMMENT '对账日期',
  `opening_minor` bigint NOT NULL COMMENT '期初余额（分）',
  `credit_minor` bigint NOT NULL COMMENT '当日收入合计（分）',
  `debit_minor` bigint NOT NULL COMMENT '当日支出合计（分）',
  `closing_minor` bigint NOT NULL COMMENT '期末余额（分）',
  `txn_count` int NOT NULL COMMENT '笔数',
  `status` varchar(16) NOT NULL DEFAULT 'GENERATED' COMMENT '状态：GENERATED/CONFIRMED',
  `created_at` datetime(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_bank_statement_no` (`statement_no`),
  UNIQUE KEY `uk_bank_statement_acct_date` (`account_no`, `statement_date`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='日终对账单';

CREATE TABLE IF NOT EXISTS `card_auth` (
  `id` bigint NOT NULL COMMENT '主键（雪花）',
  `auth_no` varchar(40) NOT NULL COMMENT '授权流水号（发卡行生成）',
  `request_id` varchar(64) DEFAULT NULL COMMENT '请求方流水（幂等）',
  `card_no_masked` varchar(32) NOT NULL COMMENT '卡号掩码',
  `card_bin` varchar(8) DEFAULT NULL COMMENT '卡 BIN',
  `amount_minor` bigint NOT NULL COMMENT '授权金额（分）',
  `currency` varchar(3) NOT NULL COMMENT '币种',
  `merchant_name` varchar(120) DEFAULT NULL COMMENT '商户名称',
  `mcc` varchar(8) DEFAULT NULL COMMENT '商户类别码',
  `channel` varchar(24) DEFAULT NULL COMMENT '受理渠道：ECOM/POS',
  `result` varchar(16) NOT NULL COMMENT '结果：APPROVED/DECLINED/THREE_DS',
  `response_code` varchar(8) NOT NULL COMMENT '应答码：00 批准/51 余额不足/05 不予承兑/14 卡号无效/61 超限额/91 发卡行不可用',
  `response_msg` varchar(200) DEFAULT NULL COMMENT '应答说明',
  `three_ds` tinyint NOT NULL DEFAULT 0 COMMENT '是否要求 3DS 挑战：1 是',
  `created_at` datetime(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_card_auth_no` (`auth_no`),
  KEY `idx_card_auth_request` (`request_id`),
  KEY `idx_card_auth_time` (`created_at`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='发卡行授权流水';

CREATE TABLE IF NOT EXISTS `bank_user` (
  `id` bigint NOT NULL COMMENT '主键（雪花）',
  `username` varchar(40) NOT NULL COMMENT '登录名',
  `real_name` varchar(40) NOT NULL COMMENT '姓名',
  `dept` varchar(60) DEFAULT NULL COMMENT '部门',
  `password_hash` varchar(120) NOT NULL COMMENT '口令散列（SHA-256 + salt）',
  `role` varchar(24) NOT NULL DEFAULT 'OPERATOR' COMMENT '角色：ADMIN 管理员/OPERATOR 经办/AUDITOR 复核',
  `status` varchar(16) NOT NULL DEFAULT 'ACTIVE' COMMENT '状态：ACTIVE/DISABLED',
  `last_login_at` datetime(6) DEFAULT NULL COMMENT '最近登录时间',
  `created_at` datetime(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_bank_user_username` (`username`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='网银用户';

-- 账户种子：人民币备付金户、外汇备付金户、结算资金池、营运户
INSERT IGNORE INTO `bank_account`
(`id`,`account_no`,`account_name`,`account_type`,`currency`,`balance_minor`,`available_minor`,`status`,`owner_ref`)
VALUES
(1000000000000000001,'6217000000000001','财付宝网络科技（上海）有限公司-人民币备付金','PIA_CNY','CNY',8264500000,8264500000,'ACTIVE','PLATFORM'),
(1000000000000000002,'6217000000000002','财付宝网络科技（上海）有限公司-美元备付金','PIA_FX','USD',128600000,128600000,'ACTIVE','PLATFORM'),
(1000000000000000003,'6217000000000003','财付宝结算资金池','SETTLE_POOL','CNY',2143000000,2143000000,'ACTIVE','PLATFORM'),
(1000000000000000004,'6217000000000004','财付宝营运户','OPERATING','CNY',385000000,385000000,'ACTIVE','PLATFORM');

-- 网银用户：admin / bank123（演示凭据，明文口令仅用于本地联调）
INSERT IGNORE INTO `bank_user` (`id`,`username`,`real_name`,`dept`,`password_hash`,`role`,`status`)
VALUES
(2000000000000000001,'admin','陈思远','资金运营部','0595d0fa0f6b716e4f3e4989f915f874b2851de2feb32c43e5b5aa6ee15409b6','ADMIN','ACTIVE'),
(2000000000000000002,'wangfang','王芳','清算作业组','0595d0fa0f6b716e4f3e4989f915f874b2851de2feb32c43e5b5aa6ee15409b6','OPERATOR','ACTIVE');
-- 口令散列为 SHA-256("bank123")