-- 25 操作员口令
-- 网银登录改由操作员表托底：在 operator 表在册的人用它自己的口令登录，
-- 不在册的仍回落到原来的 bank_user，避免演示账号（wangfang）登不进来。

alter table bank_operator
  add column password_hash varchar(64) default null comment '口令散列（SHA-256）' after phone;

-- 演示口令统一 bank123，与 bank_user 种子同一口径
update bank_operator
   set password_hash = sha2('bank123', 256)
 where password_hash is null;