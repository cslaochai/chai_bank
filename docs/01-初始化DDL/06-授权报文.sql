-- 卡授权报文：按 ISO 8583 组包留痕，便于排查「卡组织到底回了什么」
ALTER TABLE card_auth
    ADD COLUMN mti          VARCHAR(8)  DEFAULT NULL COMMENT '报文类型：0100 授权请求 / 0110 授权响应' AFTER lifecycle,
    ADD COLUMN iso_request  TEXT        DEFAULT NULL COMMENT 'ISO 8583 请求报文（MTI+位图+域，十六进制）' AFTER mti,
    ADD COLUMN iso_response TEXT        DEFAULT NULL COMMENT 'ISO 8583 响应报文' AFTER iso_request;