-- V5와 함께 처음 배포한다. 두 테이블에 이미 행이 있으면 NOT NULL 컬럼을 더하다 실패하고, 데이터는 지우지 않는다.

-- 직무는 개발자에게만 있다.
ALTER TABLE local_interview_meetup ALTER COLUMN job_role DROP NOT NULL;
ALTER TABLE local_interview_meetup_participant ALTER COLUMN job_role DROP NOT NULL;

-- 참여 기록의 id는 다른 사람에게 보내는 값이라 UUID를 쓴다.
ALTER TABLE local_interview_meetup_participant DROP CONSTRAINT pk_local_interview_meetup_participant;
ALTER TABLE local_interview_meetup_participant DROP COLUMN id;
ALTER TABLE local_interview_meetup_participant ADD COLUMN id UUID NOT NULL;
ALTER TABLE local_interview_meetup_participant ADD CONSTRAINT pk_local_interview_meetup_participant PRIMARY KEY (id);

CREATE INDEX idx_meetup_participant_meetup_status
    ON local_interview_meetup_participant (meetup_id, status);

-- 정확한 장소를 볼 수 없는 사람에게 보내는 점. 실제 위치에서 200~400m 떨어져 있고, 검색과 거리는 이 점으로 계산한다.
ALTER TABLE local_interview_meetup ADD COLUMN approximate_latitude DOUBLE PRECISION NOT NULL;
ALTER TABLE local_interview_meetup ADD COLUMN approximate_longitude DOUBLE PRECISION NOT NULL;

DROP INDEX idx_meetup_lat_lng;
CREATE INDEX idx_meetup_approximate_lat_lng
    ON local_interview_meetup (approximate_latitude, approximate_longitude);

CREATE INDEX idx_meetup_host
    ON local_interview_meetup (host_user_id, created_at);

ALTER TABLE local_interview_meetup ADD COLUMN cancelled_at TIMESTAMP WITH TIME ZONE;
