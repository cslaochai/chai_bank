-- 日终对账文件登记表：一个法人一天一份，给收单方拉取勾对
CREATE TABLE IF NOT EXISTS bank_recon_file (
    id BIGINT PRIMARY KEY AUTO_INCREMENT COMMENT '主键',
    file_no VARCHAR(40) NOT NULL COMMENT '文件号 RFC 前缀',
    org_no VARCHAR(20) NOT NULL COMMENT '法人号',
    biz_date DATE NOT NULL COMMENT '业务日期',
    file_name VARCHAR(80) NOT NULL COMMENT '文件名',
    line_count INT NOT NULL DEFAULT 0 COMMENT '明细笔数',
    credit_minor BIGINT NOT NULL DEFAULT 0 COMMENT '贷记合计（分）',
    debit_minor BIGINT NOT NULL DEFAULT 0 COMMENT '借记合计（分）',
    checksum VARCHAR(20) NOT NULL COMMENT '校验值',
    status VARCHAR(20) NOT NULL DEFAULT 'GENERATED' COMMENT '状态',
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '生成时间',
    UNIQUE KEY uk_recon_file_no (file_no),
    KEY idx_recon_org_date (org_no, biz_date)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT = '日终对账文件';