-- 19. 清算文件版本：卡组织当日更正重出
-- 说明：同一法人 + 日期 + 币种允许存在多个版本，版本号 1 为原始文件；
--       更正重出时旧版本置 SUPERSEDED，仅保留最新版为有效文件。
ALTER TABLE bank_settle_file
    ADD COLUMN revision INT NOT NULL DEFAULT 1 COMMENT '文件版本：1 原始，2 起为当日更正重出';

UPDATE bank_settle_file SET revision = 1 WHERE revision IS NULL;

-- 唯一键从「法人 + 日期 + 币种」放宽到带版本，允许同日多版本共存
ALTER TABLE bank_settle_file DROP INDEX uk_settle_org_day_cur;
ALTER TABLE bank_settle_file
    ADD UNIQUE KEY uk_settle_org_day_cur_rev (org_no, biz_date, currency, revision);