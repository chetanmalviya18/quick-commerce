CREATE TABLE processed_events (
  event_id VARCHAR(64) NOT NULL,
  topic VARCHAR(100) NOT NULL,
  processed_at DATETIME(6) NOT NULL,
  PRIMARY KEY (event_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
