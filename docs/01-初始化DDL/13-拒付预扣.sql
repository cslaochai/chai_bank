-- 拒付资金预扣：发起时冻结收单行清算头寸，成立时才实扣
USE `chaibank`;

ALTER TABLE `card_chargeback`
  ADD COLUMN `hold_minor` BIGINT NOT NULL DEFAULT 0 COMMENT '发起时冻结的资金（分）';