-- 账户限额：单笔与日累计，为空表示不限
ALTER TABLE bank_account
    ADD COLUMN single_limit_minor BIGINT NULL COMMENT '单笔限额（分），NULL 不限' AFTER available_minor,
    ADD COLUMN daily_limit_minor BIGINT NULL COMMENT '日累计限额（分），NULL 不限' AFTER single_limit_minor;

-- 备付金主账户先给一组演示值：单笔 500 万、日累计 5000 万
UPDATE bank_account
SET single_limit_minor = 500000000,
    daily_limit_minor  = 5000000000
WHERE account_no = '6217000000000001';