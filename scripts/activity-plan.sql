-- Optional schedule, stored as UTC epoch milliseconds. Legacy activities have no row.
CREATE TABLE IF NOT EXISTS community_activity_plan (
  activity_id BIGINT PRIMARY KEY,
  recruit_start BIGINT NOT NULL, recruit_end BIGINT NOT NULL,
  test_start BIGINT NOT NULL, test_end BIGINT NOT NULL,
  feedback_start BIGINT NOT NULL, feedback_end BIGINT NOT NULL,
  login_url VARCHAR(1000) NOT NULL,
  FOREIGN KEY (activity_id) REFERENCES community_test_activity(id) ON DELETE CASCADE
) ENGINE=InnoDB;
