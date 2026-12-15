-- 31-活期计息.sql
-- 活期存款按日计提、累计后结息入账；利率按币种维护，可换版本。

create table if not exists bank_demand_rate (
  rate_id        bigint       not null comment '雪花主键',
  currency       varchar(3)   not null comment '币种',
  annual_rate    decimal(8,4) not null comment '年化利率（%）',
  effective_from date         not null comment '生效日',
  status         varchar(16)  not null comment '状态：ACTIVE 生效 / CLOSED 停用',
  operator       varchar(64)  null comment '维护人',
  remark         varchar(200) null comment '备注',
  created_at     datetime(6)  not null default current_timestamp(6),
  updated_at     datetime(6)  not null default current_timestamp(6) on update current_timestamp(6),
  primary key (rate_id),
  key idx_demand_rate (currency, effective_from)
) engine = innodb default charset = utf8mb4 comment '活期存款利率';

create table if not exists bank_interest_accrual (
  accrual_id      bigint       not null comment '雪花主键',
  account_no      varchar(32)  not null comment '账号',
  currency        varchar(3)   not null comment '币种',
  biz_date        date         not null comment '计提日',
  principal_minor bigint       not null comment '计息本金（分）',
  annual_rate     decimal(8,4) not null comment '当日执行年化利率（%）',
  interest_minor  bigint       not null comment '计提利息（分）',
  status          varchar(16)  not null comment '状态：ACCRUED 已计提 / SETTLED 已结息',
  settle_no       varchar(40)  null comment '结息流水号',
  settled_at      datetime(6)  null comment '结息时间',
  created_at      datetime(6)  not null default current_timestamp(6),
  primary key (accrual_id),
  unique key uk_accrual (account_no, biz_date),
  key idx_accrual_status (status)
) engine = innodb default charset = utf8mb4 comment '活期计息明细';

insert into bank_demand_rate (rate_id, currency, annual_rate, effective_from, status, operator, remark) values
 (1001, 'CNY', 0.3500, '2026-01-01', 'ACTIVE', 'admin', '人民币活期挂牌利率'),
 (1002, 'USD', 0.2500, '2026-01-01', 'ACTIVE', 'admin', '美元活期挂牌利率'),
 (1003, 'EUR', 0.1000, '2026-01-01', 'ACTIVE', 'admin', '欧元活期挂牌利率'),
 (1004, 'HKD', 0.2000, '2026-01-01', 'ACTIVE', 'admin', '港币活期挂牌利率'),
 (1005, 'SGD', 0.1500, '2026-01-01', 'ACTIVE', 'admin', '新元活期挂牌利率');