-- 30-对客开户.sql
-- 客户主档落地后，账户要能开在客户名下，并在关户时留痕。

alter table bank_account add column customer_no varchar(32) null comment '所属客户号，仅对客结算户有值' after owner_ref;
alter table bank_account add column close_reason varchar(120) null comment '关户原因' after status;
alter table bank_account add column closed_at datetime(6) null comment '关户时间' after close_reason;

create index idx_account_customer on bank_account (customer_no);

-- 存量账户回填：owner_ref 里存的是客户号的，搬到 customer_no
update bank_account set customer_no = owner_ref where owner_ref like 'CIF%' and customer_no is null;