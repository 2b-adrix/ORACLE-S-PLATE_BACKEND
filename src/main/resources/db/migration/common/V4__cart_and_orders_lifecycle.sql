-- Single-restaurant cart enforcement, order lifecycle, status audit trail, and delivery dispatch

CREATE TABLE IF NOT EXISTS carts (
    id VARCHAR(255) PRIMARY KEY,
    user_id VARCHAR(255) NOT NULL UNIQUE REFERENCES users(id) ON DELETE CASCADE,
    restaurant_id VARCHAR(255) REFERENCES restaurants(id),
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP
);

ALTER TABLE cart_items ADD COLUMN IF NOT EXISTS cart_id VARCHAR(255) REFERENCES carts(id) ON DELETE CASCADE;
ALTER TABLE cart_items ADD COLUMN IF NOT EXISTS restaurant_id VARCHAR(255) REFERENCES restaurants(id);

ALTER TABLE orders ADD COLUMN IF NOT EXISTS order_number VARCHAR(64);
ALTER TABLE orders ADD COLUMN IF NOT EXISTS restaurant_id VARCHAR(255) REFERENCES restaurants(id);
ALTER TABLE orders ADD COLUMN IF NOT EXISTS city_id VARCHAR(255) REFERENCES cities(id);
ALTER TABLE orders ADD COLUMN IF NOT EXISTS idempotency_key VARCHAR(128);
ALTER TABLE orders ADD COLUMN IF NOT EXISTS delivery_lat DOUBLE PRECISION;
ALTER TABLE orders ADD COLUMN IF NOT EXISTS delivery_lng DOUBLE PRECISION;
ALTER TABLE orders ADD COLUMN IF NOT EXISTS pickup_lat DOUBLE PRECISION;
ALTER TABLE orders ADD COLUMN IF NOT EXISTS pickup_lng DOUBLE PRECISION;
ALTER TABLE orders ADD COLUMN IF NOT EXISTS item_subtotal NUMERIC(12, 2);
ALTER TABLE orders ADD COLUMN IF NOT EXISTS tax_amount NUMERIC(12, 2);
ALTER TABLE orders ADD COLUMN IF NOT EXISTS discount_amount NUMERIC(12, 2);
ALTER TABLE orders ADD COLUMN IF NOT EXISTS delivery_fee NUMERIC(12, 2);
ALTER TABLE orders ADD COLUMN IF NOT EXISTS payment_status VARCHAR(32) DEFAULT 'PENDING';
ALTER TABLE orders ADD COLUMN IF NOT EXISTS cod_collection_status VARCHAR(32);
ALTER TABLE orders ADD COLUMN IF NOT EXISTS delivery_otp_hash VARCHAR(255);
ALTER TABLE orders ADD COLUMN IF NOT EXISTS estimated_prep_minutes INTEGER;
ALTER TABLE orders ADD COLUMN IF NOT EXISTS rejection_reason VARCHAR(500);
ALTER TABLE orders ADD COLUMN IF NOT EXISTS placed_at TIMESTAMP WITH TIME ZONE DEFAULT CURRENT_TIMESTAMP;
ALTER TABLE orders ADD COLUMN IF NOT EXISTS delivered_at TIMESTAMP WITH TIME ZONE;

ALTER TABLE order_items ADD COLUMN IF NOT EXISTS restaurant_id VARCHAR(255) REFERENCES restaurants(id);
ALTER TABLE order_items ADD COLUMN IF NOT EXISTS unit_price_snapshot NUMERIC(12, 2);
ALTER TABLE order_items ADD COLUMN IF NOT EXISTS line_total NUMERIC(12, 2);

CREATE TABLE IF NOT EXISTS order_status_history (
    id VARCHAR(255) PRIMARY KEY,
    order_id VARCHAR(255) NOT NULL REFERENCES orders(id) ON DELETE CASCADE,
    from_status VARCHAR(64),
    to_status VARCHAR(64) NOT NULL,
    actor_user_id VARCHAR(255) REFERENCES users(id),
    actor_role VARCHAR(32),
    note VARCHAR(500),
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE TABLE IF NOT EXISTS delivery_assignments (
    id VARCHAR(255) PRIMARY KEY,
    order_id VARCHAR(255) NOT NULL REFERENCES orders(id) ON DELETE CASCADE,
    delivery_partner_id VARCHAR(255) NOT NULL REFERENCES users(id),
    attempt_number INTEGER NOT NULL DEFAULT 1,
    distance_km NUMERIC(6, 2),
    search_radius_km INTEGER,
    status VARCHAR(32) NOT NULL,
    offered_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    expires_at TIMESTAMP WITH TIME ZONE,
    responded_at TIMESTAMP WITH TIME ZONE,
    completed_at TIMESTAMP WITH TIME ZONE,
    assigned_by_admin_id VARCHAR(255),
    version BIGINT NOT NULL DEFAULT 0
);

CREATE TABLE IF NOT EXISTS delivery_location_history (
    id VARCHAR(255) PRIMARY KEY,
    assignment_id VARCHAR(255) REFERENCES delivery_assignments(id) ON DELETE CASCADE,
    delivery_partner_id VARCHAR(255) NOT NULL REFERENCES users(id),
    lat DOUBLE PRECISION NOT NULL,
    lng DOUBLE PRECISION NOT NULL,
    speed REAL,
    bearing REAL,
    recorded_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE UNIQUE INDEX IF NOT EXISTS uq_orders_order_number ON orders(order_number);
CREATE UNIQUE INDEX IF NOT EXISTS uq_orders_idempotency_key ON orders(idempotency_key);
CREATE INDEX IF NOT EXISTS idx_orders_user_placed ON orders(user_id, placed_at);
CREATE INDEX IF NOT EXISTS idx_orders_restaurant_status ON orders(restaurant_id, status);
CREATE INDEX IF NOT EXISTS idx_orders_city_status ON orders(city_id, status);
CREATE INDEX IF NOT EXISTS idx_order_status_history_order ON order_status_history(order_id, created_at);
CREATE INDEX IF NOT EXISTS idx_delivery_assignments_partner_status ON delivery_assignments(delivery_partner_id, status);
CREATE INDEX IF NOT EXISTS idx_delivery_assignments_order_status ON delivery_assignments(order_id, status);
