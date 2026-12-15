-- 18. 清算文件投递与回执
-- 文件生成后要送出去（模拟 SFTP），对方回执才算完；失败可重投，重投次数留痕

create table if not exists bank_file_delivery (
  id bigint not null comment '雪花主键',
  delivery_no varchar(32) not null comment '投递编号',
  file_no varchar(32) null comment '来源清算文件号',
  file_type varchar(16) not null comment 'VSS_CLEARING / STATEMENT / NETTING',
  biz_date date not null comment '业务日期',
  org_no varchar(16) null comment '法人',
  currency varchar(8) null comment '币种',
  file_name varchar(128) not null comment '文件名',
  file_size int not null default 0 comment '字节数',
  checksum varchar(64) null comment '文件校验值',
  channel varchar(16) not null default 'SFTP' comment '投递通道',
  status varchar(16) not null comment 'PENDING / SENT / ACKED / FAILED',
  retry_count int not null default 0 comment '重投次数',
  sent_at datetime null comment '发送时间',
  acked_at datetime null comment '回执时间',
  remark varchar(255) null comment '备注/失败原因',
  created_at datetime not null comment '创建时间',
  updated_at datetime not null comment '更新时间',
  primary key (id),
  unique key uk_delivery_no (delivery_no),
  key idx_status (status),
  key idx_file_no (file_no)
) engine = InnoDB default charset = utf8mb4 comment '清算文件投递';