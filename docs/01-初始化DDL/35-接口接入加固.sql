-- 35-接口接入加固.sql
-- 1) partner_key：加密钥标识、生效/失效窗口、IP 白名单、配额、最近使用时间，唯一键改成「合作方 + 密钥标识」，支持双钥并行轮换
-- 2) api_call_log：机机接口调用审计

alter table partner_key
    add column key_id varchar(32) not null default 'K1' comment '密钥标识，请求头 X-Key-Id' after partner_name,
    add column effective_from datetime(6) null comment '生效时间，空表示登记即生效' after status,
    add column allowed_ips varchar(512) null comment 'IP 白名单，逗号分隔，支持 CIDR' after expires_at,
    add column qps int null comment '每秒配额，空取全局默认' after allowed_ips,
    add column require_signature tinyint(1) not null default 1 comment '是否强制签名' after qps,
    add column last_used_at datetime(6) null comment '最近一次验签通过时间' after require_signature;

-- expires_at 在 08-合作方密钥.sql 里已有，这里只把它用起来，不再重复加列

alter table partner_key drop index uk_partner_code;
alter table partner_key add unique key uk_partner_key (partner_code, key_id);

create table if not exists api_call_log (
    id           bigint       not null comment '主键，雪花号',
    partner_code varchar(32)  null comment '合作方编码，未签名调用为空',
    key_id       varchar(32)  null comment '密钥标识',
    method       varchar(8)   not null comment 'HTTP 方法',
    path         varchar(255) not null comment '路径含 query',
    ip           varchar(64)  null comment '调用方 IP',
    status_code  int          not null comment 'HTTP 状态码',
    result       varchar(16)  not null comment 'PASS / REJECT / UNSIGNED',
    reason       varchar(255) null comment '拒绝原因',
    took_ms      int          not null default 0 comment '耗时毫秒',
    body_digest  varchar(64)  null comment '请求体摘要，不存明文',
    occurred_at  datetime(6)  not null comment '调用时间',
    primary key (id),
    key idx_api_call_partner (partner_code, occurred_at),
    key idx_api_call_time (occurred_at)
) engine = InnoDB default charset = utf8mb4 comment '机机接口调用审计';
