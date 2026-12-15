-- 账户限额：单笔与日累计，为空表示不限
ALTER TABLE bank_account
    ADD COLUMN single_limit_minor BIGINT NULL COMMENT '单笔限额（分），NULL 不限' AFTER available_minor,
    ADD COLUMN daily_limit_minor BIGINT NULL COMMENT '日累计限额（分），NULL 不限' AFTER single_limit_minor;

-- 种子账户一律不限：备付金主账户每天动账量大，写死限额会挡住正常出款与批量，
-- 演示限额请在账户页按需临时设置，用完清空。