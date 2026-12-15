-- 27 对公定期存款：利率档 + 存单
-- 利率按期限档维护，存单开立时锁定当时利率，到期或提前支取按锁定利率与活期利率分别计息

create table if not exists bank_deposit_rate (
  rate_id bigint not null comment '主键',
  term_months int not null comment '期限（月）',
  term_name varchar(32) not null comment '期限名称',
  annual_rate decimal(8,4) not null comment '年化利率（百分数）',
  min_amount_minor bigint not null default 0 comment '起存金额（分）',
  early_rate decimal(8,4) not null default 0.3000 comment '提前支取按活期年化',
  enabled tinyint not null default 1 comment '是否在售',
  updated_at datetime not null comment '维护时间',
  primary key (rate_id),
  unique key uk_deposit_term (term_months)
) engine = innodb default charset = utf8mb4 comment '定期存款利率档';

create table if not exists bank_time_deposit (
  deposit_id bigint not null comment '主键',
  deposit_no varchar(32) not null comment '存单编号',
  account_no varchar(32) not null comment '资金来源活期户',
  amount_minor bigint not null comment '本金（分）',
  term_months int not null comment '期限（月）',
  annual_rate decimal(8,4) not null comment '锁定年化利率',
  interest_minor bigint not null default 0 comment '到期利息（分），到期时结算',
  start_date date not null comment '起存日',
  maturity_date date not null comment '到期日',
  auto_renew tinyint not null default 0 comment '是否自动转存',
  status varchar(16) not null comment 'ACTIVE 存续 / MATURED 已到期 / WITHDRAWN 已支取',
  operator varchar(32) not null comment '开立经办',
  withdrawn_by varchar(32) default null comment '支取经办',
  withdrawn_at datetime default null comment '支取时间',
  paid_interest_minor bigint not null default 0 comment '实付利息（分）',
  remark varchar(255) default null comment '备注',
  created_at datetime not null comment '开立时间',
  primary key (deposit_id),
  unique key uk_time_deposit_no (deposit_no),
  key idx_time_deposit_status (status, maturity_date),
  key idx_time_deposit_account (account_no, created_at)
) engine = innodb default charset = utf8mb4 comment '对公定期存单';

insert into bank_deposit_rate (rate_id, term_months, term_name, annual_rate, min_amount_minor, early_rate, enabled, updated_at)
values (710000000000000001, 3, '三个月', 1.1500, 1000000, 0.3000, 1, now()),
       (710000000000000002, 6, '六个月', 1.3500, 1000000, 0.3000, 1, now()),
       (710000000000000003, 12, '一年', 1.5500, 1000000, 0.3000, 1, now()),
       (710000000000000004, 24, '二年', 1.6500, 2000000, 0.3000, 1, now()),
       (710000000000000005, 36, '三年', 2.0000, 5000000, 0.3000, 1, now())
on duplicate key update annual_rate = values(annual_rate), term_name = values(term_name);