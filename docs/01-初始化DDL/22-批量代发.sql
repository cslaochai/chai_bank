-- 22 批量代发：代发工资 / 批量付款
-- 批次管审批与总额，明细逐笔执行、逐笔回写成功或失败原因

CREATE TABLE IF NOT EXISTS bank_batch_payment (
  id BIGINT PRIMARY KEY COMMENT '雪花主键',
  batch_no VARCHAR(32) NOT NULL COMMENT '批次号',
  org_no VARCHAR(16) NOT NULL DEFAULT 'CHB-CN' COMMENT '发起法人',
  payer_account_no VARCHAR(32) NOT NULL COMMENT '付款账号',
  batch_type VARCHAR(16) NOT NULL COMMENT '批次类型：PAYROLL 代发工资 / PAYOUT 批量付款 / REFUND 批量退款',
  total_count INT NOT NULL DEFAULT 0 COMMENT '明细笔数',
  success_count INT NOT NULL DEFAULT 0 COMMENT '成功笔数',
  fail_count INT NOT NULL DEFAULT 0 COMMENT '失败笔数',
  total_amount_minor BIGINT NOT NULL DEFAULT 0 COMMENT '明细合计（分）',
  currency VARCHAR(8) NOT NULL DEFAULT 'CNY' COMMENT '币种',
  status VARCHAR(24) NOT NULL COMMENT '状态：VALIDATED 已校验 / PENDING_APPROVAL 待复核 / PROCESSING 执行中 / DONE 全部成功 / PARTIAL_FAILED 部分失败 / FAILED 全部失败 / REJECTED 已退回 / CANCELLED 已撤销',
  maker VARCHAR(32) NOT NULL COMMENT '录入人',
  checker VARCHAR(32) DEFAULT NULL COMMENT '复核人',
  checked_at DATETIME DEFAULT NULL COMMENT '复核时间',
  reject_reason VARCHAR(255) DEFAULT NULL COMMENT '退回或撤销原因',
  purpose VARCHAR(255) DEFAULT NULL COMMENT '用途',
  remark VARCHAR(255) DEFAULT NULL COMMENT '备注',
  created_at DATETIME NOT NULL COMMENT '创建时间',
  updated_at DATETIME NOT NULL COMMENT '更新时间',
  UNIQUE KEY uk_batch_no (batch_no),
  KEY idx_status (status),
  KEY idx_payer (payer_account_no),
  KEY idx_created (created_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='批量代发批次';

CREATE TABLE IF NOT EXISTS bank_batch_payment_item (
  id BIGINT PRIMARY KEY COMMENT '雪花主键',
  batch_no VARCHAR(32) NOT NULL COMMENT '批次号',
  seq_no INT NOT NULL COMMENT '批内序号，从 1 起',
  payee_name VARCHAR(128) NOT NULL COMMENT '收款户名',
  payee_account_no VARCHAR(32) NOT NULL COMMENT '收款账号',
  payee_bank VARCHAR(128) DEFAULT NULL COMMENT '收款开户行',
  payee_bank_code VARCHAR(32) DEFAULT NULL COMMENT '收款行清算成员号',
  amount_minor BIGINT NOT NULL COMMENT '金额（分）',
  status VARCHAR(16) NOT NULL COMMENT '状态：PENDING 待执行 / SUCCESS 成功 / FAILED 失败',
  fail_reason VARCHAR(255) DEFAULT NULL COMMENT '失败原因',
  transfer_no VARCHAR(32) DEFAULT NULL COMMENT '对应转账指令号',
  created_at DATETIME NOT NULL COMMENT '创建时间',
  KEY idx_batch (batch_no, seq_no),
  KEY idx_status (status)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='批量代发明细';