-- 3DS2 认证会话：一笔待认证的授权对应一条，记录 AReq/ARes 与挑战结果
CREATE TABLE IF NOT EXISTS three_ds_session (
    id                 BIGINT      NOT NULL COMMENT '主键',
    trans_id           VARCHAR(64) NOT NULL COMMENT '3DSServerTransID',
    auth_no            VARCHAR(32) NOT NULL COMMENT '授权流水号',
    message_version    VARCHAR(8)  NOT NULL DEFAULT '2.2.0' COMMENT '协议版本',
    device_channel     VARCHAR(16) NOT NULL DEFAULT '02' COMMENT '01 App / 02 Browser / 03 3DS Requestor Initiated',
    challenge_required TINYINT     NOT NULL DEFAULT 0 COMMENT '是否需要挑战',
    challenge_result   VARCHAR(16)          DEFAULT NULL COMMENT 'AUTHENTICATED / FAILED',
    eci                VARCHAR(8)           DEFAULT NULL COMMENT 'ECI，05 认证通过 / 07 未认证',
    cavv               VARCHAR(64)          DEFAULT NULL COMMENT 'CAVV/AAV',
    ds_trans_id        VARCHAR(64)          DEFAULT NULL COMMENT 'DS 交易号',
    status             VARCHAR(16) NOT NULL DEFAULT 'INITIATED' COMMENT 'INITIATED / CHALLENGED / AUTHENTICATED / FAILED',
    created_at         DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP,
    completed_at       DATETIME             DEFAULT NULL,
    PRIMARY KEY (id),
    UNIQUE KEY uk_3ds_trans (trans_id),
    KEY idx_3ds_auth (auth_no)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='3DS2 认证会话';