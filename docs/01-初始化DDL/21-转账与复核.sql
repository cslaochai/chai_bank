-- 21. 转账与双人复核 + 收款人簿
-- 说明：录入与复核分离（maker-checker），超阈值强制复核；收款人簿按法人维护，防止随手填错账号。

CREATE TABLE IF NOT EXISTS bank_transfer_order (
    id BIGINT NOT NULL COMMENT '主键',
    transfer_no VARCHAR(32) NOT NULL COMMENT '转账指令号，录入方生成，幂等键',
    org_no VARCHAR(16) NOT NULL COMMENT '发起法人',
    transfer_type VARCHAR(16) NOT NULL COMMENT '类型：INTERNAL/DOMESTIC/OVERSEAS',
    payer_account_no VARCHAR(32) NOT NULL COMMENT '付款账号',
    payee_name VARCHAR(128) NOT NULL COMMENT '收款户名',
    payee_account_no VARCHAR(32) NOT NULL COMMENT '收款账号',
    payee_bank VARCHAR(128) DEFAULT NULL COMMENT '收款开户行',
    payee_bank_code VARCHAR(16) DEFAULT NULL COMMENT '收款行清算成员号或联行号',
    amount_minor BIGINT NOT NULL COMMENT '金额（分）',
    fee_minor BIGINT NOT NULL DEFAULT 0 COMMENT '手续费（分）',
    currency VARCHAR(8) NOT NULL COMMENT '币种',
    purpose VARCHAR(255) DEFAULT NULL COMMENT '附言/用途',
    status VARCHAR(24) NOT NULL COMMENT '状态：PENDING_APPROVAL/APPROVED/PROCESSING/SUCCESS/REJECTED/CANCELLED',
    maker VARCHAR(32) NOT NULL COMMENT '录入人',
    checker VARCHAR(32) DEFAULT NULL COMMENT '复核人，必须与录入人不同',
    checked_at DATETIME DEFAULT NULL COMMENT '复核时间',
    reject_reason VARCHAR(255) DEFAULT NULL COMMENT '退回原因',
    clearing_msg_id VARCHAR(32) DEFAULT NULL COMMENT '跨行/跨境的清算报文号',
    settle_txn_no VARCHAR(32) DEFAULT NULL COMMENT '行内转账的对方流水号',
    submitted_at DATETIME NOT NULL COMMENT '录入时间',
    completed_at DATETIME DEFAULT NULL COMMENT '终态时间',
    remark VARCHAR(255) DEFAULT NULL COMMENT '备注',
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
    PRIMARY KEY (id),
    UNIQUE KEY uk_transfer_no (transfer_no),
    KEY idx_status (status),
    KEY idx_payer (payer_account_no),
    KEY idx_submitted (submitted_at)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT '转账指令';

CREATE TABLE IF NOT EXISTS bank_transfer_approval (
    id BIGINT NOT NULL COMMENT '主键',
    approval_no VARCHAR(32) NOT NULL COMMENT '复核流水号',
    transfer_no VARCHAR(32) NOT NULL COMMENT '转账指令号',
    action VARCHAR(16) NOT NULL COMMENT '动作：SUBMIT/APPROVE/REJECT/CANCEL',
    operator VARCHAR(32) NOT NULL COMMENT '操作人',
    comment VARCHAR(255) DEFAULT NULL COMMENT '意见',
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '发生时间',
    PRIMARY KEY (id),
    UNIQUE KEY uk_approval_no (approval_no),
    KEY idx_transfer (transfer_no)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT '转账复核留痕';

CREATE TABLE IF NOT EXISTS bank_payee (
    id BIGINT NOT NULL COMMENT '主键',
    payee_no VARCHAR(32) NOT NULL COMMENT '收款人编号',
    org_no VARCHAR(16) NOT NULL DEFAULT 'CHB-CN' COMMENT '归属法人，收款人簿按法人和客户隔离',
    payee_name VARCHAR(128) NOT NULL COMMENT '收款户名',
    payee_account_no VARCHAR(32) NOT NULL COMMENT '收款账号',
    payee_bank VARCHAR(128) DEFAULT NULL COMMENT '收款开户行',
    payee_bank_code VARCHAR(16) DEFAULT NULL COMMENT '收款行成员号或联行号',
    payee_type VARCHAR(16) NOT NULL COMMENT '类型：PERSONAL/CORPORATE/INTERNAL',
    currency VARCHAR(8) NOT NULL DEFAULT 'CNY' COMMENT '币种',
    status VARCHAR(16) NOT NULL DEFAULT 'ACTIVE' COMMENT '状态：ACTIVE/DISABLED',
    use_count INT NOT NULL DEFAULT 0 COMMENT '累计使用次数',
    remark VARCHAR(255) DEFAULT NULL COMMENT '备注',
    created_by VARCHAR(32) DEFAULT NULL COMMENT '维护人',
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
    PRIMARY KEY (id),
    UNIQUE KEY uk_payee_no (payee_no),
    UNIQUE KEY uk_org_account (org_no, payee_account_no, payee_bank_code),
    KEY idx_org (org_no)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT '收款人簿';

INSERT IGNORE INTO bank_payee (id, payee_no, org_no, payee_name, payee_account_no, payee_bank, payee_bank_code, payee_type, currency, status, created_by, remark) VALUES
(1, 'PY20261215000001', 'CHB-CN', '陈思远', '6217000000000011', '中国工商银行长沙分行', 'BK_ICBC', 'PERSONAL', 'CNY', 'ACTIVE', 'admin', '常用个人收款人'),
(2, 'PY20261215000002', 'CHB-CN', '深圳市启程科技有限公司', '6217000000000012', '招商银行深圳分行', 'BK_CMB', 'CORPORATE', 'CNY', 'ACTIVE', 'admin', '供应商货款'),
(3, 'PY20261215000003', 'CHB-CN', '财付宝营运户', '6217000000000004', '本行', NULL, 'INTERNAL', 'CNY', 'ACTIVE', 'admin', '行内划转，手续费入这个户'),
(4, 'PY20261215000004', 'CHB-SG', 'SEA TRADING PTE LTD', '6217000000000021', 'HSBC Singapore', 'BK_HSBC', 'CORPORATE', 'USD', 'ACTIVE', 'admin', '境外供应商');