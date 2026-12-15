-- 拒付（chargeback）、清算排队与日间透支额度
USE `chaibank`;

CREATE TABLE IF NOT EXISTS `card_chargeback` (
  `id`             BIGINT       NOT NULL COMMENT '雪花主键',
  `chargeback_no`  VARCHAR(40)  NOT NULL COMMENT '拒付单号 CB+时间戳',
  `auth_no`        VARCHAR(40)  NOT NULL COMMENT '原授权流水号',
  `card_no_masked` VARCHAR(32)           DEFAULT NULL COMMENT '卡号掩码',
  `merchant_name`  VARCHAR(128)          DEFAULT NULL COMMENT '商户名称',
  `amount_minor`   BIGINT       NOT NULL COMMENT '拒付金额（分）',
  `currency`       VARCHAR(8)   NOT NULL COMMENT '币种',
  `org_no`         VARCHAR(32)  NOT NULL COMMENT '发卡法人 CHB-CN / CHB-SG',
  `reason_code`    VARCHAR(8)   NOT NULL COMMENT '拒付原因码 13.1/13.2/13.3/13.6/13.7/12.6',
  `reason_text`    VARCHAR(128)          DEFAULT NULL COMMENT '原因说明',
  `stage`          VARCHAR(24)  NOT NULL COMMENT '阶段 FIRST / REPRESENTMENT / ARBITRATION',
  `status`         VARCHAR(24)  NOT NULL COMMENT '状态 INITIATED / ACCEPTED / REJECTED / ARBITRATED / CLOSED',
  `due_date`       DATE                  DEFAULT NULL COMMENT '收单行答复截止日',
  `payload`        TEXT                  COMMENT '拒付报文（ISO 8583 域映射 JSON）',
  `mac`            VARCHAR(32)           DEFAULT NULL COMMENT '报文鉴别码前 16 位',
  `settle_ref`     VARCHAR(40)           DEFAULT NULL COMMENT '账务流水号',
  `created_at`     DATETIME              DEFAULT NULL,
  `updated_at`     DATETIME              DEFAULT NULL,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_cb_no` (`chargeback_no`),
  KEY `idx_cb_auth` (`auth_no`)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT = '卡组织拒付单';

ALTER TABLE `bank_participant`
  ADD COLUMN `overdraft_limit_minor` BIGINT NOT NULL DEFAULT 0 COMMENT '日间透支额度（分），超出即排队';

CREATE TABLE IF NOT EXISTS `bank_clearing_queue` (
  `id`           BIGINT      NOT NULL COMMENT '雪花主键',
  `msg_id`       VARCHAR(40) NOT NULL COMMENT 'pacs.008 报文号',
  `sender_no`    VARCHAR(32) NOT NULL COMMENT '付款成员',
  `receiver_no`  VARCHAR(32) NOT NULL COMMENT '收款成员',
  `amount_minor` BIGINT      NOT NULL COMMENT '金额（分）',
  `currency`     VARCHAR(8)  NOT NULL COMMENT '币种',
  `status`       VARCHAR(16) NOT NULL COMMENT 'QUEUED / RELEASED / DROPPED',
  `reason`       VARCHAR(64)          DEFAULT NULL COMMENT '入队原因',
  `created_at`   DATETIME             DEFAULT NULL,
  `released_at`  DATETIME             DEFAULT NULL,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_q_msg` (`msg_id`),
  KEY `idx_q_status` (`status`)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT = '清算排队';

-- 种子：直接参与者的日间透支额度，外部同业为 0
UPDATE `bank_participant` SET `overdraft_limit_minor` = 50000000  WHERE `participant_no` = 'CHAI_CN';
UPDATE `bank_participant` SET `overdraft_limit_minor` = 2000000   WHERE `participant_no` = 'CHAI_OS';
UPDATE `bank_participant` SET `overdraft_limit_minor` = 100000000 WHERE `participant_no` = 'PAY_CP01';