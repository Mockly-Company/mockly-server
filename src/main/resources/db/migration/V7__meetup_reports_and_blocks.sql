CREATE TABLE meetup_report (
    id UUID NOT NULL,
    meetup_id UUID NOT NULL,
    reporter_id UUID NOT NULL,
    reported_user_id UUID,
    reported_nickname VARCHAR(255),
    reported_message VARCHAR(300),
    reason VARCHAR(20) NOT NULL,
    detail VARCHAR(500),
    status VARCHAR(20) NOT NULL,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL,
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL,
    CONSTRAINT pk_meetup_report PRIMARY KEY (id),
    CONSTRAINT fk_meetup_report_meetup FOREIGN KEY (meetup_id) REFERENCES local_interview_meetup (id),
    CONSTRAINT fk_meetup_report_reporter FOREIGN KEY (reporter_id) REFERENCES users (id),
    CONSTRAINT fk_meetup_report_reported_user FOREIGN KEY (reported_user_id) REFERENCES users (id)
);

CREATE INDEX idx_meetup_report_status
    ON meetup_report (status, created_at);

CREATE INDEX idx_meetup_report_meetup
    ON meetup_report (meetup_id);

CREATE INDEX idx_meetup_report_reported_user
    ON meetup_report (reported_user_id);

CREATE TABLE user_block (
    id UUID NOT NULL,
    blocker_id UUID NOT NULL,
    blocked_id UUID NOT NULL,
    nickname VARCHAR(255),
    meetup_title VARCHAR(100) NOT NULL,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL,
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL,
    CONSTRAINT pk_user_block PRIMARY KEY (id),
    CONSTRAINT fk_user_block_blocker FOREIGN KEY (blocker_id) REFERENCES users (id),
    CONSTRAINT fk_user_block_blocked FOREIGN KEY (blocked_id) REFERENCES users (id),
    CONSTRAINT uk_user_block UNIQUE (blocker_id, blocked_id),
    CONSTRAINT ck_user_block_not_self CHECK (blocker_id <> blocked_id)
);

CREATE INDEX idx_user_block_blocked
    ON user_block (blocked_id, blocker_id);
