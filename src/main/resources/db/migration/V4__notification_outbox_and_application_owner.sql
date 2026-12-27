-- 현재 버전에는 소유권 이전 API가 없으므로 현재 소유자를 신청 당시 소유자로 보존한다.
ALTER TABLE loan_applications ADD COLUMN owner_id bigint REFERENCES users(id);
UPDATE loan_applications a SET owner_id=b.owner_id FROM user_books b WHERE b.id=a.user_book_id;
ALTER TABLE loan_applications ALTER COLUMN owner_id SET NOT NULL;
CREATE INDEX idx_application_owner ON loan_applications(owner_id,id DESC);
CREATE INDEX idx_application_applicant ON loan_applications(applicant_id,id DESC);
CREATE INDEX idx_contract_owner ON loan_histories(owner_id,id DESC);
CREATE INDEX idx_contract_borrower ON loan_histories(loaner_id,id DESC);
CREATE TABLE notification_outbox (
    id varchar(36) PRIMARY KEY,
    payload text NOT NULL,
    status varchar(10) NOT NULL CHECK(status IN ('PENDING','SENT')),
    attempts integer NOT NULL DEFAULT 0 CHECK(attempts>=0),
    created_at timestamptz NOT NULL,
    next_attempt_at timestamptz NOT NULL,
    sent_at timestamptz,
    last_error varchar(255),
    CHECK((status='PENDING' AND sent_at IS NULL) OR (status='SENT' AND sent_at IS NOT NULL))
);
CREATE INDEX idx_outbox_due ON notification_outbox(next_attempt_at,created_at,id) WHERE status='PENDING';
