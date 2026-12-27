-- 이용자의 위치를 언제 무엇에 썼는지 남기는 기록. 좌표는 넣지 않는다.
-- recipient는 위치를 넘겨받은 곳이고, 아무에게도 넘기지 않으면 NULL이다.
CREATE TABLE location_usage_record (
    id UUID NOT NULL,
    user_id UUID NOT NULL,
    acquisition_route VARCHAR(20) NOT NULL,
    purpose VARCHAR(30) NOT NULL,
    recipient VARCHAR(100),
    created_at TIMESTAMP WITH TIME ZONE NOT NULL,
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL,
    CONSTRAINT pk_location_usage_record PRIMARY KEY (id),
    CONSTRAINT fk_location_usage_record_user FOREIGN KEY (user_id) REFERENCES users (id)
);

CREATE INDEX idx_location_usage_record_user
    ON location_usage_record (user_id, created_at);
