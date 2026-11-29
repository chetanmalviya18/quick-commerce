CREATE TABLE orders (
                        id BIGINT NOT NULL AUTO_INCREMENT,
                        public_id CHAR(36) NOT NULL,
                        user_id BIGINT NOT NULL,
                        idempotency_key VARCHAR(64) NOT NULL,
                        request_hash CHAR(64) NOT NULL,
                        status VARCHAR(30) NOT NULL,
                        subtotal_paise BIGINT NOT NULL,
                        delivery_fee_paise BIGINT NOT NULL,
                        total_paise BIGINT NOT NULL,
                        address_line VARCHAR(255) NOT NULL,
                        latitude DOUBLE NOT NULL,
                        longitude DOUBLE NOT NULL,
                        reserved_until DATETIME(6) NULL,
                        cancel_reason VARCHAR(50) NULL,
                        created_at DATETIME(6) NOT NULL,
                        updated_at DATETIME(6) NOT NULL,
                        PRIMARY KEY (id),
                        CONSTRAINT uk_orders_public_id UNIQUE (public_id),
                        CONSTRAINT uk_orders_user_key UNIQUE (user_id, idempotency_key)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE INDEX idx_orders_status_reserved ON orders (status, reserved_until);
CREATE INDEX idx_orders_user_created ON orders (user_id, created_at);

CREATE TABLE order_items (
                             order_id BIGINT NOT NULL,
                             product_id BIGINT NOT NULL,
                             sku VARCHAR(64) NOT NULL,
                             name VARCHAR(255) NOT NULL,
                             quantity INT NOT NULL,
                             unit_price_paise BIGINT NOT NULL,
                             PRIMARY KEY (order_id, product_id),
                             CONSTRAINT fk_order_items_order FOREIGN KEY (order_id) REFERENCES orders (id),
                             CONSTRAINT chk_order_items_quantity CHECK (quantity > 0)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;