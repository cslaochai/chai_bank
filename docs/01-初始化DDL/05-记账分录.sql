-- 银行记账分录：每笔流水生成借贷两腿，日终可出试算平衡表
CREATE TABLE IF NOT EXISTS bank_ledger_account (
    id BIGINT PRIMARY KEY AUTO_INCREMENT COMMENT '主键',
    code VARCHAR(10) NOT NULL COMMENT '科目号',
    name VARCHAR(60) NOT NULL COMMENT '科目名称',
    type VARCHAR(20) NOT NULL COMMENT 'ASSET 资产 / LIABILITY 负债',
    UNIQUE KEY uk_ledger_code (code)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT = '会计科目';

INSERT INTO bank_ledger_account (code, name, type) VALUES
    ('1001', '存放同业款项', 'ASSET'),
    ('2001', '单位活期存款', 'LIABILITY')
ON DUPLICATE KEY UPDATE name = VALUES(name);

CREATE TABLE IF NOT EXISTS bank_ledger_entry (
    id BIGINT PRIMARY KEY AUTO_INCREMENT COMMENT '主键',
    voucher_no VARCHAR(40) NOT NULL COMMENT '凭证号，一笔业务一个凭证',
    entry_no INT NOT NULL COMMENT '凭证内分录序号',
    txn_no VARCHAR(40) NOT NULL COMMENT '银行流水号',
    account_no VARCHAR(32) NOT NULL COMMENT '银行账户',
    ledger_code VARCHAR(10) NOT NULL COMMENT '科目号',
    ledger_name VARCHAR(60) NOT NULL COMMENT '科目名称',
    direction CHAR(1) NOT NULL COMMENT 'D 借 / C 贷',
    amount_minor BIGINT NOT NULL COMMENT '金额（分）',
    currency VARCHAR(8) NOT NULL COMMENT '币种',
    biz_type VARCHAR(32) DEFAULT NULL COMMENT '业务类型',
    ref_no VARCHAR(64) DEFAULT NULL COMMENT '业务单号',
    occurred_at DATETIME NOT NULL COMMENT '发生时间',
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '记账时间',
    UNIQUE KEY uk_entry_txn_no (txn_no, entry_no),
    KEY idx_entry_ledger (ledger_code),
    KEY idx_entry_account (account_no)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT = '记账分录';