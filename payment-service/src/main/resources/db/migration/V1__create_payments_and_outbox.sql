CREATE TABLE payments (
                          id BIGINT NOT NULL AUTO_INCREMENT,
                          public_id CHAR(36) NOT NULL,
                          order_id CHAR(36) NOT NULL,
                          user_id BIGINT NOT NULL,
                          amount_paise BIGINT NOT NULL,
                          currency CHAR(3) NOT NULL,
                          status VARCHAR(20) NOT NULL,
                          razorpay_order_id VARCHAR(64) NOT NULL,
                          razorpay_payment_id VARCHAR(64) NULL,
                          razorpay_refund_id VARCHAR(64) NULL,
                          last_failure_reason VARCHAR(255) NULL,
                          created_at DATETIME(6) NOT NULL,
                          updated_at DATETIME(6) NOT NULL,
                          PRIMARY KEY (id),
                          CONSTRAINT uk_payments_public_id UNIQUE (public_id),
                          CONSTRAINT uk_payments_order UNIQUE (order_id),
                          CONSTRAINT uk_payments_razorpay_order UNIQUE (razorpay_order_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE INDEX idx_payments_razorpay_payment ON payments (razorpay_payment_id);

CREATE TABLE outbox_events (
                               id BIGINT NOT NULL AUTO_INCREMENT,
                               topic VARCHAR(100) NOT NULL,
                               event_key VARCHAR(64) NOT NULL,
                               payload VARCHAR(2000) NOT NULL,
                               status VARCHAR(10) NOT NULL,
                               attempts INT NOT NULL,
                               created_at DATETIME(6) NOT NULL,
                               sent_at DATETIME(6) NULL,
                               PRIMARY KEY (id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE INDEX idx_outbox_status_id ON outbox_events (status, id);