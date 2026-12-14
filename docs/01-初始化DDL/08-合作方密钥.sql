-- 合作方密钥：系统间接口签名用的公钥登记表。
-- 演示环境不做 CA，直接「一方持私钥签、另一方按登记的公钥验」；
-- 生产上换成 CA 签发的证书，把 subject/issuer/serial 一并入库即可。
CREATE TABLE IF NOT EXISTS partner_key (
    id           BIGINT       NOT NULL COMMENT '主键，雪花号',
    partner_code VARCHAR(32)  NOT NULL COMMENT '合作方编码',
    partner_name VARCHAR(64)  NOT NULL COMMENT '合作方名称',
    key_alg      VARCHAR(32)  NOT NULL DEFAULT 'SHA256withECDSA' COMMENT '签名算法',
    public_key   TEXT         NOT NULL COMMENT '公钥（X.509 DER 的 Base64）',
    fingerprint  VARCHAR(64)  NOT NULL COMMENT '公钥指纹，SHA-256 前 32 位',
    status       VARCHAR(16)  NOT NULL DEFAULT 'ACTIVE' COMMENT 'ACTIVE / DISABLED',
    created_at   DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '登记时间',
    expires_at   DATETIME     NULL COMMENT '到期时间，空表示长期',
    PRIMARY KEY (id),
    UNIQUE KEY uk_partner_code (partner_code)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT '合作方接口签名公钥';

INSERT INTO partner_key (id, partner_code, partner_name, key_alg, public_key, fingerprint, status)
VALUES (406357541199999101, 'CHAIPAY', 'ChaiPay 跨境收单平台', 'SHA256withECDSA',
        'MFkwEwYHKoZIzj0CAQYIKoZIzj0DAQcDQgAE17N9X89a0O7xQt7UK7QngPmBqzn4CNXEghCdYVWpnhIDkNKo50mEewiUX07qhhsXFK5Hs+UjDhGjtQqiVZSw/w==',
        '66bd9822b3b3631930bb40f682adfc58', 'ACTIVE')
ON DUPLICATE KEY UPDATE public_key = VALUES(public_key), fingerprint = VALUES(fingerprint), status = 'ACTIVE';