-- 17. 报文签名密钥版本与监管报送
-- 签名密钥：保留历史公钥，轮换后旧报文仍可验签

create table if not exists bank_signing_key (
  id bigint not null comment '雪花主键',
  key_version int not null comment '密钥版本，从 1 递增',
  algorithm varchar(32) not null comment '签名算法',
  curve varchar(32) not null comment '曲线',
  public_key varchar(600) not null comment 'X.509 公钥 Base64',
  private_key varchar(600) not null comment 'PKCS#8 私钥 Base64（演示明文）',
  fingerprint varchar(64) not null comment '公钥 SHA-256 前 32 位',
  status varchar(16) not null comment 'ACTIVE / RETIRED',
  created_at datetime not null comment '生成时间',
  retired_at datetime null comment '停用时间',
  primary key (id),
  unique key uk_key_version (key_version)
) engine = InnoDB default charset = utf8mb4 comment '报文签名密钥';

alter table bank_clearing_message
  add column sign_key_version int null comment '签名密钥版本' after signature;

-- 监管报送：大额自动生成，可疑人工登记

create table if not exists bank_regulatory_report (
  id bigint not null comment '雪花主键',
  report_no varchar(32) not null comment '报送编号',
  report_type varchar(16) not null comment 'LARGE 大额 / SUSPICIOUS 可疑',
  biz_date date not null comment '营业日',
  ref_type varchar(16) null comment '来源类型 CLEARING / CARD_AUTH / MANUAL',
  ref_no varchar(64) null comment '来源单号',
  account_no varchar(32) null comment '本方账号',
  counterparty varchar(128) null comment '对手方',
  amount_minor bigint not null default 0 comment '金额（分）',
  currency varchar(8) not null default 'CNY' comment '币种',
  threshold_minor bigint null comment '触发阈值（分）',
  status varchar(16) not null comment 'PENDING / SUBMITTED / ACCEPTED',
  submitted_at datetime null comment '报送时间',
  remark varchar(255) null comment '备注',
  created_at datetime not null comment '创建时间',
  updated_at datetime not null comment '更新时间',
  primary key (id),
  unique key uk_report_no (report_no),
  key idx_type_status (report_type, status),
  key idx_biz_date (biz_date)
) engine = InnoDB default charset = utf8mb4 comment '监管报送';