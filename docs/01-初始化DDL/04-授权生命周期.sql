-- 授权生命周期：预授权 / 请款 / 撤销
ALTER TABLE card_auth
    ADD COLUMN auth_type VARCHAR(20) NOT NULL DEFAULT 'AUTH' COMMENT 'AUTH 直接授权 / PRE_AUTH 预授权 / CAPTURE 请款' AFTER three_ds,
    ADD COLUMN related_auth_no VARCHAR(40) DEFAULT NULL COMMENT '关联授权号，请款指向预授权' AFTER auth_type,
    ADD COLUMN captured_minor BIGINT NOT NULL DEFAULT 0 COMMENT '已请款金额（分）' AFTER related_auth_no,
    ADD COLUMN lifecycle VARCHAR(20) NOT NULL DEFAULT 'NONE' COMMENT 'NONE/OPEN/PARTIAL/CLOSED/VOIDED' AFTER captured_minor;

CREATE INDEX idx_card_auth_related ON card_auth (related_auth_no);