-- 36-接口证书链.sql
-- 1) api_trust_anchor：机机接口信任锚（CA 根 / 二级 CA），可手工粘贴 PEM 或从 CA 公开端点拉取
-- 2) partner_cert：合作方客户端证书台账，序列号与 partner_code + key_id 绑定，未登记或已停用不接受

-- 3) api_call_log 补证书序列号：证书模式下靠它回溯到具体那张证书
alter table api_call_log
    add column cert_serial varchar(128) null comment '客户端证书序列号' after key_id;

create table if not exists api_trust_anchor (
    id          bigint       not null comment '主键，雪花号',
    anchor_name varchar(64)  not null comment '名称，如 省级CA根 / ChaiBank 子CA',
    anchor_type varchar(16)  not null default 'ROOT' comment 'ROOT-根CA SUB_CA-二级CA',
    subject_cn  varchar(255) not null comment '主体 CN',
    issuer_cn   varchar(255) null comment '签发者 CN',
    serial_hex  varchar(128) not null comment '证书序列号（16 进制）',
    fingerprint varchar(64)  not null comment 'SHA-256 指纹前 32 位',
    cert_pem    text         not null comment '证书 PEM',
    valid_from  datetime     null comment '生效时间',
    valid_to    datetime     null comment '过期时间',
    source      varchar(16)  not null default 'MANUAL' comment 'MANUAL-手工粘贴 CA_PULL-CA 公开端点拉取',
    source_url  varchar(255) null comment '拉取地址',
    status      varchar(16)  not null default 'ACTIVE' comment 'ACTIVE / DISABLED',
    created_at  datetime     not null default current_timestamp comment '登记时间',
    primary key (id),
    unique key uk_anchor_serial (serial_hex),
    key idx_anchor_status (status)
) engine = InnoDB default charset = utf8mb4 comment '机机接口信任锚';

create table if not exists partner_cert (
    id            bigint       not null comment '主键，雪花号',
    partner_code  varchar(32)  not null comment '合作方编码',
    key_id        varchar(32)  not null default 'K1' comment '密钥标识，与 partner_key 对齐',
    serial_hex    varchar(128) not null comment '证书序列号（16 进制）',
    subject_cn    varchar(255) not null comment '主体 CN',
    issuer_cn     varchar(255) null comment '签发者 CN',
    cert_pem      text         not null comment '证书 PEM（叶子证书）',
    valid_from    datetime     null comment '生效时间',
    valid_to      datetime     null comment '过期时间',
    status        varchar(16)  not null default 'ACTIVE' comment 'ACTIVE / DISABLED',
    revoked_at    datetime     null comment '停用时间',
    revoke_reason varchar(255) null comment '停用原因',
    created_at    datetime     not null default current_timestamp comment '登记时间',
    primary key (id),
    unique key uk_partner_cert_serial (serial_hex),
    key idx_partner_cert_owner (partner_code, key_id)
) engine = InnoDB default charset = utf8mb4 comment '合作方客户端证书';
