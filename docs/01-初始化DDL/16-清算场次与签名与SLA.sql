-- 清算场次（批量时点）、报文非对称签名、工单 SLA
-- 说明：
-- 1) 清算分场次：日间实时（DAYTIME）、日终批量（END_OF_DAY）、次日清算（NEXT_DAY），每场有截止时间与关场统计；
-- 2) 报文除 HMAC 鉴别码外，再用 EC 私钥签一份非对称签名，供对方用公钥验签；
-- 3) 工单按优先级设答复时限（P1 2 小时 / P2 8 小时 / P3 24 小时），超期由调度器打标。

CREATE TABLE IF NOT EXISTS bank_settlement_session (
  id            BIGINT       NOT NULL COMMENT '主键（雪花）',
  session_no    VARCHAR(32)  NOT NULL COMMENT '场次号',
  biz_date      DATE         NOT NULL COMMENT '营业日',
  window_code   VARCHAR(16)  NOT NULL COMMENT 'DAYTIME 日间实时 / END_OF_DAY 日终批量 / NEXT_DAY 次日清算',
  cut_time      VARCHAR(5)   NOT NULL COMMENT '截止时间 HH:mm',
  status        VARCHAR(16)  NOT NULL DEFAULT 'OPEN' COMMENT 'OPEN 收单中 / CLOSED 已关场',
  msg_count     INT          NOT NULL DEFAULT 0 COMMENT '关场时统计的报文笔数',
  amount_minor  BIGINT       NOT NULL DEFAULT 0 COMMENT '关场时统计的报文金额（分）',
  opened_at     DATETIME     NULL COMMENT '开市时间',
  closed_at     DATETIME     NULL COMMENT '关市时间',
  closed_by     VARCHAR(32)  NULL COMMENT '关场操作人',
  created_at    DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updated_at    DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (id),
  UNIQUE KEY uk_session_no (session_no),
  KEY idx_biz_date (biz_date, status)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='清算场次';

ALTER TABLE bank_clearing_message
  ADD COLUMN session_no VARCHAR(32) NULL COMMENT '所属清算场次' AFTER msg_type,
  ADD COLUMN signature VARCHAR(255) NULL COMMENT 'EC 私钥签名（Base64）' AFTER mac;

ALTER TABLE bank_exception_ticket
  ADD COLUMN due_at DATETIME NULL COMMENT '答复时限（按优先级）' AFTER priority,
  ADD COLUMN escalated TINYINT NOT NULL DEFAULT 0 COMMENT '1 已超期升级' AFTER status;