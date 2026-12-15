-- 营业日（银行账务日切）与差错工单
-- 说明：账务按营业日划分，日切后旧日期封账只读；差错工单承接清算失败、退汇、拒付等需要人工跟进的单据。

CREATE TABLE IF NOT EXISTS bank_business_date (
  id            BIGINT       NOT NULL COMMENT '主键（雪花）',
  biz_date      DATE         NOT NULL COMMENT '营业日',
  status        VARCHAR(16)  NOT NULL COMMENT 'OPEN 营业中 / CUT 已日切',
  prev_date     DATE         NULL     COMMENT '上一营业日',
  opened_at     DATETIME     NULL     COMMENT '开日时间',
  cut_at        DATETIME     NULL     COMMENT '日切时间',
  cut_by        VARCHAR(32)  NULL     COMMENT '日切操作人',
  created_at    DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updated_at    DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (id),
  UNIQUE KEY uk_biz_date (biz_date),
  KEY idx_status (status)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='营业日';

CREATE TABLE IF NOT EXISTS bank_exception_ticket (
  id             BIGINT        NOT NULL COMMENT '主键（雪花）',
  ticket_no      VARCHAR(32)   NOT NULL COMMENT '工单号',
  category       VARCHAR(24)   NOT NULL COMMENT '类别：CLEARING 清算 / RETURN 退汇 / CHARGEBACK 拒付 / RECON 对账 / CARD 卡片 / OTHER',
  source_ref     VARCHAR(64)   NULL     COMMENT '来源单据号（报文号/拒付号/批次号）',
  title          VARCHAR(128)  NOT NULL COMMENT '标题',
  detail         VARCHAR(512)  NULL     COMMENT '描述',
  amount_minor   BIGINT        NULL     COMMENT '涉及金额（分）',
  currency       VARCHAR(8)    NULL     COMMENT '币种',
  org_no         VARCHAR(16)   NULL     COMMENT '所属法人',
  priority       VARCHAR(8)    NOT NULL DEFAULT 'P3' COMMENT 'P1 紧急 / P2 高 / P3 普通',
  status         VARCHAR(16)   NOT NULL DEFAULT 'OPEN' COMMENT 'OPEN 待处理 / PROCESSING 处理中 / RESOLVED 已解决 / CLOSED 已关闭',
  assignee       VARCHAR(32)   NULL     COMMENT '处理人',
  resolution     VARCHAR(512)  NULL     COMMENT '处理结论',
  biz_date       DATE          NULL     COMMENT '所属营业日',
  created_at     DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updated_at     DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  closed_at      DATETIME      NULL     COMMENT '关闭时间',
  PRIMARY KEY (id),
  UNIQUE KEY uk_ticket_no (ticket_no),
  KEY idx_status (status),
  KEY idx_category (category)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='差错工单';

INSERT INTO bank_business_date (id, biz_date, status, prev_date, opened_at)
SELECT 1000000000000000901, CURDATE(), 'OPEN', DATE_SUB(CURDATE(), INTERVAL 1 DAY), NOW()
WHERE NOT EXISTS (SELECT 1 FROM bank_business_date WHERE status = 'OPEN');