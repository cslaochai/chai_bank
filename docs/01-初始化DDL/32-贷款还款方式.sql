ALTER TABLE bank_loan
    ADD COLUMN repay_method varchar(24) NOT NULL DEFAULT 'EQUAL_INSTALLMENT' COMMENT '还款方式' AFTER annual_rate,
    ADD COLUMN term_months int NOT NULL DEFAULT 1 COMMENT '期限（月）' AFTER repay_method;

UPDATE bank_loan
SET term_months = GREATEST(1, ROUND(DATEDIFF(due_date, drawdown_date) / 30))
WHERE term_months = 1;

CREATE INDEX idx_loan_method ON bank_loan (repay_method);