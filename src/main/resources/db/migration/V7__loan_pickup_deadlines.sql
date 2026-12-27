ALTER TABLE loan_histories ADD COLUMN approved_at timestamptz;
ALTER TABLE loan_histories ADD COLUMN pickup_expires_at timestamptz;
-- Unknown original approval times remain NULL; existing approvals get the confirmed grace period.
UPDATE loan_histories SET pickup_expires_at=CURRENT_TIMESTAMP+INTERVAL '72 hours' WHERE loan_status='APPROVED';
ALTER TABLE loan_histories ADD CONSTRAINT ck_pickup_deadline CHECK (
    (approved_at IS NULL OR (pickup_expires_at IS NOT NULL AND pickup_expires_at=approved_at+INTERVAL '72 hours'))
    AND (loan_status<>'APPROVED' OR pickup_expires_at IS NOT NULL)
);
CREATE INDEX idx_approved_pickup_expiry ON loan_histories(pickup_expires_at,user_book_id) WHERE loan_status='APPROVED';
