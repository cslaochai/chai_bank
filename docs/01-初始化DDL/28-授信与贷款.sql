-- 28 授信与流动资金贷款：额度占用 / 放款入账 / 还款本息 / 逾期
-- 额度按客户挂一处，提款占额度、还款释放；贷款按放款日到还款日按实际天数计息

create table if not exists bank_credit (
  credit_id bigint not null comment '主键',
  credit_no varchar(32) not null comment '授信编号',
  customer_name varchar(128) not null comment '客户名称',
  org_no varchar(16) not null comment '归属法人',
  currency varchar(3) not null default 'CNY' comment '币种',
  total_minor bigint not null comment '授信总额（分）',
  used_minor bigint not null default 0 comment '已占用额度（分）',
  annual_rate decimal(8,4) not null default 3.8500 comment '执行年化利率',
  expire_date date not null comment '额度到期日',
  status varchar(16) not null comment 'ACTIVE 生效 / FROZEN 冻结 / CLOSED 结清关闭',
  operator varchar(32) not null comment '开立经办',
  remark varchar(255) default null comment '备注',
  created_at datetime not null comment '开立时间',
  updated_at datetime not null comment '更新时间',
  primary key (credit_id),
  unique key uk_credit_no (credit_no),
  key idx_credit_status (status, expire_date)
) engine = innodb default charset = utf8mb4 comment '授信额度';

create table if not exists bank_loan (
  loan_id bigint not null comment '主键',
  loan_no varchar(32) not null comment '借据号',
  credit_no varchar(32) not null comment '授信编号',
  account_no varchar(32) not null comment '放款入账账户',
  amount_minor bigint not null comment '本金（分）',
  annual_rate decimal(8,4) not null comment '执行年化利率',
  drawdown_date date not null comment '放款日',
  due_date date not null comment '到期日',
  repaid_minor bigint not null default 0 comment '已还本金（分）',
  paid_interest_minor bigint not null default 0 comment '已付利息（分）',
  status varchar(16) not null comment 'ACTIVE 在贷 / REPAID 已结清 / OVERDUE 逾期',
  operator varchar(32) not null comment '放款经办',
  repaid_at datetime default null comment '结清时间',
  remark varchar(255) default null comment '备注',
  created_at datetime not null comment '创建时间',
  primary key (loan_id),
  unique key uk_loan_no (loan_no),
  key idx_loan_credit (credit_no),
  key idx_loan_status (status, due_date)
) engine = innodb default charset = utf8mb4 comment '流动资金贷款借据';

-- 种子：一笔生效授信，便于直接点着测
insert into bank_credit (credit_id, credit_no, customer_name, org_no, currency, total_minor, used_minor, annual_rate, expire_date, status, operator, remark, created_at, updated_at)
values (720000000000000001, 'CR20261215000001', '财付宝网络科技（上海）有限公司', 'CHB-CN', 'CNY', 200000000, 0, 3.8500, date_add(curdate(), interval 1 year), 'ACTIVE', 'admin', '年度综合授信', now(), now())
on duplicate key update total_minor = values(total_minor), annual_rate = values(annual_rate);