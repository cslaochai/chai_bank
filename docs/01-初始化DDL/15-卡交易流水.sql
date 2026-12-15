-- 卡交易流水：卡片侧的钱动过哪些次，用于卡片详情页对账

CREATE TABLE IF NOT EXISTS bank_card_txn (
  id                  BIGINT       NOT NULL COMMENT '主键（雪花）',
  txn_no              VARCHAR(32)  NOT NULL COMMENT '卡流水号',
  card_no_masked      VARCHAR(32)  NOT NULL COMMENT '卡号掩码',
  biz_type            VARCHAR(24)  NOT NULL COMMENT 'AUTH 授权扣款 / REFUND 退款 / TOPUP 入金 / CHARGEBACK 拒付退款',
  direction           VARCHAR(8)   NOT NULL COMMENT 'DEBIT 出账 / CREDIT 入账',
  amount_minor        BIGINT       NOT NULL COMMENT '金额（分）',
  balance_after_minor BIGINT       NOT NULL COMMENT '记账后卡余额（分）',
  currency            VARCHAR(8)   NOT NULL COMMENT '币种',
  ref_no              VARCHAR(64)  NULL     COMMENT '关联单号（授权号/拒付号）',
  remark              VARCHAR(255) NULL     COMMENT '备注',
  created_at          DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (id),
  UNIQUE KEY uk_txn_no (txn_no),
  KEY idx_card (card_no_masked, created_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='卡交易流水';