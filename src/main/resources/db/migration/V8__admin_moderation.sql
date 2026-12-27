ALTER TABLE users ADD COLUMN role VARCHAR(20) DEFAULT 'USER' NOT NULL;
ALTER TABLE users ADD CONSTRAINT ck_users_role CHECK (role IN ('USER', 'ADMIN'));

-- 동네면접 이용을 정지한 시각과 모임을 숨긴 시각. 그렇지 않으면 NULL
ALTER TABLE users ADD COLUMN local_interview_suspended_at TIMESTAMP WITH TIME ZONE;
ALTER TABLE local_interview_meetup ADD COLUMN hidden_at TIMESTAMP WITH TIME ZONE;

-- 관리자가 무엇을 왜 처리했는지 남기는 기록
CREATE TABLE admin_action (
    id UUID NOT NULL,
    admin_id UUID NOT NULL,
    type VARCHAR(30) NOT NULL,
    target_id UUID NOT NULL,
    note VARCHAR(500),
    created_at TIMESTAMP WITH TIME ZONE NOT NULL,
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL,
    CONSTRAINT pk_admin_action PRIMARY KEY (id),
    CONSTRAINT fk_admin_action_admin FOREIGN KEY (admin_id) REFERENCES users (id)
);
