-- 24 账户冻结与止付
-- 全额冻结：账户 status 置 FROZEN，只收不付，动账 SQL 带 status='ACTIVE' 条件，天然拦住
-- 部分冻结：账面余额不动，只减可用余额，解冻时加回
-- 止付：余额与可用都不动，只在出款入口按登记拦

create table if not exists bank_account_freeze (
  id              bigint       not null primary key comment '雪花主键',
  freeze_no       varchar(32)  not null comment '冻结编号',
  account_no      varchar(32)  not null comment '账号',
  freeze_type     varchar(16)  not null comment 'FULL 全额冻结 / PARTIAL 部分冻结 / STOP_PAY 止付',
  reason_code     varchar(16)  not null comment 'JUDICIAL 司法冻结 / RISK 风控冻结 / ANOMALY 账户异常 / CUSTOMER 客户申请 / ARREAR 欠费止付',
  reason          varchar(255)          default null comment '冻结说明',
  amount_minor    bigint       not null default 0 comment '部分冻结金额（分），全额与止付为 0',
  status          varchar(16)  not null default 'ACTIVE' comment 'ACTIVE 冻结中 / RELEASED 已解冻 / EXPIRED 已到期',
  operator        varchar(32)  not null comment '经办人登录名',
  expire_at       datetime              default null comment '到期时间，空为长期',
  released_by     varchar(32)           default null comment '解冻经办人',
  released_at     datetime              default null comment '解冻时间',
  release_reason  varchar(255)          default null comment '解冻原因',
  created_at      datetime     not null default current_timestamp comment '创建时间',
  updated_at      datetime     not null default current_timestamp on update current_timestamp comment '更新时间',
  unique key uk_freeze_no (freeze_no),
  key idx_freeze_acct (account_no, status),
  key idx_freeze_status (status, expire_at)
) engine = InnoDB default charset = utf8mb4 comment = '账户冻结登记';