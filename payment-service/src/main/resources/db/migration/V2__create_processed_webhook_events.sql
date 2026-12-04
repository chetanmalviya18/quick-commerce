CREATE TABLE processed_webhook_events (
                                          event_id VARCHAR(64) NOT NULL,
                                          received_at DATETIME(6) NOT NULL,
                                          PRIMARY KEY (event_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;