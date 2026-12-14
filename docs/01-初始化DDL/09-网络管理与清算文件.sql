-- 卡组织报文层：网络管理日志 + 清算文件
CREATE TABLE IF NOT EXISTS bank_network_log (
  id            BIGINT       NOT NULL COMMENT '主键',
  mti           VARCHAR(4)   NOT NULL COMMENT '报文类型 0800/0810',
  stan          VARCHAR(6)   DEFAULT NULL COMMENT '流水号 DE11',
  manage_code   VARCHAR(6)   DEFAULT NULL COMMENT '网络管理码 DE70',
  request_hex   TEXT         COMMENT '请求报文十六进制',
  response_hex  TEXT         COMMENT '响应报文十六进制',
  request_mac   VARCHAR(32)  DEFAULT NULL COMMENT '请求 MAC DE64',
  mac_valid     TINYINT(1)   DEFAULT NULL COMMENT 'MAC 复算是否一致',
  response_code VARCHAR(4)   DEFAULT NULL COMMENT '应答码 DE39',
  rtt_ms        INT          DEFAULT NULL COMMENT '处理耗时毫秒',
  created_at    DATETIME(6)  NOT NULL COMMENT '发生时间',
  PRIMARY KEY (id),
  KEY idx_net_created (created_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='卡组织网络管理报文日志';

CREATE TABLE IF NOT EXISTS bank_settle_file (
  id            BIGINT       NOT NULL COMMENT '主键',
  file_no       VARCHAR(40)  NOT NULL COMMENT '文件号',
  org_no        VARCHAR(20)  NOT NULL COMMENT '法人号',
  biz_date      DATE         NOT NULL COMMENT '业务日期',
  card_brand    VARCHAR(20)  DEFAULT NULL COMMENT '卡品牌 VISA/UNIONPAY',
  batch_no      VARCHAR(40)  DEFAULT NULL COMMENT '批次号',
  currency      VARCHAR(8)   NOT NULL COMMENT '币种',
  record_count  INT          NOT NULL DEFAULT 0 COMMENT '明细笔数',
  credit_minor  BIGINT       NOT NULL DEFAULT 0 COMMENT '贷记合计（分）',
  debit_minor   BIGINT       NOT NULL DEFAULT 0 COMMENT '借记合计（分）',
  net_minor     BIGINT       NOT NULL DEFAULT 0 COMMENT '净额（分）',
  checksum      VARCHAR(64)  DEFAULT NULL COMMENT '文件校验值',
  content       LONGTEXT     COMMENT '文件全文',
  status        VARCHAR(20)  NOT NULL DEFAULT 'GENERATED' COMMENT 'GENERATED/CREDITED',
  created_at    DATETIME(6)  NOT NULL COMMENT '生成时间',
  PRIMARY KEY (id),
  UNIQUE KEY uk_settle_org_day_cur (org_no, biz_date, currency),
  KEY idx_settle_file_no (file_no)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='卡组织清算文件（VSS）';