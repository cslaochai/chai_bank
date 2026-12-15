-- 29 客户主档：一户贯穿账户、授信、存款，证件号唯一
-- 对公与对私同一个表，靠 customer_type 区分；证件类型与风险等级走字典

create table if not exists bank_customer (
  customer_id bigint not null comment '主键',
  customer_no varchar(32) not null comment '客户号',
  customer_name varchar(128) not null comment '客户名称',
  short_name varchar(64) default null comment '简称',
  customer_type varchar(16) not null comment 'ENTERPRISE 对公 / INDIVIDUAL 对私',
  cert_type varchar(16) not null comment '证件类型：USCC 统一社会信用代码 / ID_CARD 身份证 / PASSPORT 护照',
  cert_no varchar(64) not null comment '证件号码',
  country varchar(3) not null default 'CN' comment '国别',
  industry varchar(64) default null comment '行业',
  legal_person varchar(64) default null comment '法定代表人',
  contact_name varchar(64) default null comment '联系人',
  contact_phone varchar(32) default null comment '联系电话',
  address varchar(255) default null comment '注册地址',
  risk_level varchar(16) not null default 'LOW' comment '风险等级：LOW / MEDIUM / HIGH',
  kyc_status varchar(16) not null comment 'KYC 状态：PENDING 待补 / PASSED 通过 / EXPIRED 过期',
  kyc_expire_date date default null comment '尽调有效期至',
  org_no varchar(16) not null comment '归属法人',
  status varchar(16) not null comment '状态：ACTIVE 正常 / FROZEN 冻结 / CLOSED 销户',
  operator varchar(32) not null comment '建档经办',
  remark varchar(255) default null comment '备注',
  created_at datetime not null comment '建档时间',
  updated_at datetime not null comment '更新时间',
  primary key (customer_id),
  unique key uk_customer_no (customer_no),
  unique key uk_customer_cert (cert_type, cert_no),
  key idx_customer_name (customer_name),
  key idx_customer_status (status, kyc_status)
) engine = innodb default charset = utf8mb4 comment '客户主档';

-- 授信挂客户号，便于从客户看额度、从额度回客户；老数据留空不阻塞
alter table bank_credit
  add column customer_no varchar(32) default null comment '客户号（旧数据可空）' after customer_name;

alter table bank_credit
  add key idx_credit_customer (customer_no);

-- 种子客户：与种子授信的客户名对齐
insert into bank_customer (customer_id, customer_no, customer_name, short_name, customer_type, cert_type, cert_no,
                           country, industry, legal_person, contact_name, contact_phone, address,
                           risk_level, kyc_status, kyc_expire_date, org_no, status, operator, remark, created_at, updated_at)
values
  (730000000000000001, 'CIF20261215000001', '财付宝网络科技（上海）有限公司', '财付宝', 'ENTERPRISE', 'USCC', '91310000MA1FL8XK2P',
   'CN', '软件和信息技术服务业', '陈思远', '王芳', '021-68880001', '上海市浦东新区张江路 88 号',
   'LOW', 'PASSED', date_add(curdate(), interval 2 year), 'CHB-CN', 'ACTIVE', 'admin', '存量客户，已做尽调', now(), now()),
  (730000000000000002, 'CIF20261215000002', '长沙远洋贸易有限公司', '远洋贸易', 'ENTERPRISE', 'USCC', '91430100MA4L2K7X9B',
   'CN', '批发业', '李国强', '李国强', '0731-85550002', '湖南省长沙市岳麓区麓谷大道 26 号',
   'MEDIUM', 'PENDING', date_add(curdate(), interval 30 day), 'CHB-CN', 'ACTIVE', 'chen', '待补受益人信息', now(), now()),
  (730000000000000003, 'CIF20261215000003', '新加坡星和电子私人有限公司', '星和电子', 'ENTERPRISE', 'USCC', 'SG2026XY7788',
   'SG', '电子元件制造', 'Tan Wei Ming', 'Tan Wei Ming', '+65 6788 0003', '8 Marina View, Singapore',
   'LOW', 'PASSED', date_add(curdate(), interval 3 year), 'CHB-SG', 'ACTIVE', 'wang', '境外客户，走 CHB-SG', now(), now())
on duplicate key update customer_name = values(customer_name);

update bank_credit set customer_no = 'CIF20261215000001'
 where credit_no = 'CR20261215000001' and (customer_no is null or customer_no = '');

-- 账户挂客户号：客户名下四个账户挂财付宝，两个银行自营户标 BANK_SELF
update bank_account set owner_ref = 'CIF20261215000001'
 where account_no in ('6217000000000001', '6217000000000002', '6217000000000003', '6217000000000004')
   and owner_ref = 'PLATFORM';

update bank_account set owner_ref = 'BANK_SELF'
 where account_no in ('6217000000000005', '6217000000000006')
   and owner_ref = 'CSB-SG';