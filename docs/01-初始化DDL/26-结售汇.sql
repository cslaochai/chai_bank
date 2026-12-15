-- 26 结售汇：外汇牌价与结汇/购汇成交
-- 牌价按币对存历史，成交按笔留价，事后可复算

create table if not exists bank_fx_rate (
  rate_id bigint not null comment '主键',
  pair_code varchar(16) not null comment '币对，如 USD/CNY',
  base_ccy varchar(3) not null comment '基础币种（被报价的外币）',
  quote_ccy varchar(3) not null default 'CNY' comment '报价币种',
  mid_rate decimal(18,8) not null comment '中间价',
  spot_buy decimal(18,8) not null comment '现汇买入价，客户结汇用',
  spot_sell decimal(18,8) not null comment '现汇卖出价，客户购汇用',
  source varchar(32) not null default 'CHB' comment '牌价来源',
  effective_at datetime not null comment '生效时间',
  created_at datetime not null comment '入库时间',
  primary key (rate_id),
  unique key uk_fx_rate_pair_time (pair_code, effective_at),
  key idx_fx_rate_pair (pair_code, effective_at)
) engine = innodb default charset = utf8mb4 comment '外汇牌价';

create table if not exists bank_fx_deal (
  deal_id bigint not null comment '主键',
  deal_no varchar(32) not null comment '成交编号',
  deal_type varchar(16) not null comment 'SETTLE 结汇 / PURCHASE 购汇',
  pair_code varchar(16) not null comment '币对',
  fx_account_no varchar(32) not null comment '外币账户',
  cny_account_no varchar(32) not null comment '人民币账户',
  fx_amount_minor bigint not null comment '外币金额（分）',
  rate decimal(18,8) not null comment '成交价（1 外币兑人民币）',
  cny_amount_minor bigint not null comment '折算人民币金额（分）',
  fee_minor bigint not null default 0 comment '手续费（分）',
  settle_minor bigint not null comment '客户实际收付人民币（分）',
  operator varchar(32) not null comment '经办人',
  status varchar(16) not null default 'DONE' comment '成交状态',
  remark varchar(255) default null comment '备注',
  created_at datetime not null comment '成交时间',
  primary key (deal_id),
  unique key uk_fx_deal_no (deal_no),
  key idx_fx_deal_time (created_at),
  key idx_fx_deal_type (deal_type, created_at)
) engine = innodb default charset = utf8mb4 comment '结售汇成交';

-- 种子牌价：USD/CNY 与 EUR/CNY，取整数价位便于演示口算
insert into bank_fx_rate (rate_id, pair_code, base_ccy, quote_ccy, mid_rate, spot_buy, spot_sell, source, effective_at, created_at)
values (700000000000000001, 'USD/CNY', 'USD', 'CNY', 7.12000000, 7.10000000, 7.14000000, 'CHB', date_sub(now(), interval 10 minute), now()),
       (700000000000000002, 'EUR/CNY', 'EUR', 'CNY', 7.78000000, 7.75000000, 7.81000000, 'CHB', date_sub(now(), interval 10 minute), now())
on duplicate key update mid_rate = values(mid_rate);