-- 공유 방식/기간과 기존 시각의 의미를 임의로 추정하지 않는다.
-- 기존 보유 도서/거래 행이 있으면 명시적 백필 계획을 세운 뒤 별도 전환해야 한다.
DO $$ BEGIN
    IF EXISTS (SELECT 1 FROM user_books) OR EXISTS (SELECT 1 FROM loan_histories) THEN
        RAISE EXCEPTION 'V3 requires an explicit sharing-policy and legacy-time backfill for existing book/contract rows';
    END IF;
END $$;
ALTER TABLE user_books ADD COLUMN share_type varchar(20) NOT NULL;
ALTER TABLE user_books ADD COLUMN loan_period_days integer;
ALTER TABLE user_books ADD CONSTRAINT ck_user_book_sharing CHECK (
    (share_type = 'RENT' AND loan_period_days IS NOT NULL AND loan_period_days BETWEEN 1 AND 30)
    OR (share_type = 'GIVEAWAY' AND loan_period_days IS NULL)
);
ALTER TABLE loan_histories ALTER COLUMN loan_date TYPE timestamptz USING loan_date AT TIME ZONE 'UTC';
ALTER TABLE loan_histories ALTER COLUMN return_date TYPE timestamptz USING return_date AT TIME ZONE 'UTC';
ALTER TABLE loan_histories ALTER COLUMN loan_days DROP NOT NULL;
ALTER TABLE loan_histories ALTER COLUMN loan_status TYPE varchar(20) USING
    CASE loan_status WHEN 0 THEN 'LOANED' WHEN 1 THEN 'RETURNED' WHEN 2 THEN 'CANCELED'
    WHEN 3 THEN 'REJECTED' WHEN 4 THEN 'PREOCCUPIED' ELSE 'APPROVED' END;
ALTER TABLE loan_histories ALTER COLUMN loan_status SET NOT NULL;
ALTER TABLE loan_histories ADD COLUMN owner_id bigint NOT NULL REFERENCES users(id);
ALTER TABLE loan_histories ADD COLUMN due_date timestamptz;
ALTER TABLE loan_histories ADD COLUMN extension_count integer NOT NULL DEFAULT 0;
ALTER TABLE loan_histories ADD CONSTRAINT ck_loan_contract_period CHECK (loan_days IS NULL OR loan_days BETWEEN 1 AND 30);
ALTER TABLE loan_histories ADD CONSTRAINT ck_loan_contract_extension CHECK (extension_count BETWEEN 0 AND 1);
ALTER TABLE loan_histories ADD CONSTRAINT ck_loan_contract_dates CHECK (
    loan_status NOT IN ('LOANED','RETURNED') OR
    (loan_days IS NOT NULL AND loan_date IS NOT NULL AND due_date IS NOT NULL AND due_date > loan_date)
);
CREATE UNIQUE INDEX uq_current_loan_contract ON loan_histories(user_book_id)
    WHERE loan_status IN ('APPROVED','LOANED');
