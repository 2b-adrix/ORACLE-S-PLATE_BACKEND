-- Multi-restaurant seller ownership, catalog hierarchy, and buyer addresses

CREATE TABLE IF NOT EXISTS restaurants (
    id VARCHAR(255) PRIMARY KEY,
    owner_user_id VARCHAR(255) NOT NULL REFERENCES users(id),
    city_id VARCHAR(255) NOT NULL REFERENCES cities(id),
    name VARCHAR(255) NOT NULL,
    description VARCHAR(1000),
    address VARCHAR(500) NOT NULL,
    lat DOUBLE PRECISION NOT NULL,
    lng DOUBLE PRECISION NOT NULL,
    phone VARCHAR(32),
    opening_time VARCHAR(16) NOT NULL DEFAULT '09:00',
    closing_time VARCHAR(16) NOT NULL DEFAULT '23:00',
    approval_status VARCHAR(32) NOT NULL DEFAULT 'PENDING',
    is_online BOOLEAN NOT NULL DEFAULT FALSE,
    commission_rate NUMERIC(5, 2) NOT NULL DEFAULT 15.00,
    document_url VARCHAR(500),
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE TABLE IF NOT EXISTS menu_categories (
    id VARCHAR(255) PRIMARY KEY,
    restaurant_id VARCHAR(255) NOT NULL REFERENCES restaurants(id) ON DELETE CASCADE,
    name VARCHAR(120) NOT NULL,
    display_order INTEGER NOT NULL DEFAULT 0,
    is_active BOOLEAN NOT NULL DEFAULT TRUE
);

CREATE TABLE IF NOT EXISTS buyer_addresses (
    id VARCHAR(255) PRIMARY KEY,
    user_id VARCHAR(255) NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    city_id VARCHAR(255) REFERENCES cities(id),
    label VARCHAR(64) NOT NULL,
    address_line VARCHAR(500) NOT NULL,
    landmark VARCHAR(255),
    lat DOUBLE PRECISION,
    lng DOUBLE PRECISION,
    is_default BOOLEAN NOT NULL DEFAULT FALSE,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP
);

ALTER TABLE food_items ADD COLUMN IF NOT EXISTS restaurant_id VARCHAR(255) REFERENCES restaurants(id);
ALTER TABLE food_items ADD COLUMN IF NOT EXISTS category_id VARCHAR(255) REFERENCES menu_categories(id);
ALTER TABLE food_items ADD COLUMN IF NOT EXISTS is_veg BOOLEAN NOT NULL DEFAULT TRUE;
ALTER TABLE food_items ADD COLUMN IF NOT EXISTS is_available BOOLEAN NOT NULL DEFAULT TRUE;
ALTER TABLE food_items ADD COLUMN IF NOT EXISTS created_at TIMESTAMP WITH TIME ZONE DEFAULT CURRENT_TIMESTAMP;
ALTER TABLE food_items ADD COLUMN IF NOT EXISTS updated_at TIMESTAMP WITH TIME ZONE DEFAULT CURRENT_TIMESTAMP;

-- Create a default restaurant for each existing seller or orphan food_items seller_id
INSERT INTO restaurants (id, owner_user_id, city_id, name, address, lat, lng, approval_status, is_online)
SELECT
    CONCAT('rest-', u.id),
    u.id,
    'city-gangrar',
    COALESCE(NULLIF(TRIM(u.name), ''), 'Partner Kitchen'),
    'Gangrar Main Road, Rajasthan',
    25.0488,
    74.6226,
    CASE WHEN LOWER(COALESCE(u.status, '')) = 'approved' THEN 'APPROVED' ELSE 'PENDING' END,
    CASE WHEN LOWER(COALESCE(u.status, '')) = 'approved' THEN TRUE ELSE FALSE END
FROM users u
WHERE (LOWER(COALESCE(u.role, '')) LIKE '%seller%' OR EXISTS (SELECT 1 FROM food_items f WHERE f.seller_id = u.id))
  AND NOT EXISTS (SELECT 1 FROM restaurants r WHERE r.owner_user_id = u.id);

UPDATE food_items f
SET restaurant_id = (
    SELECT r.id FROM restaurants r WHERE r.owner_user_id = f.seller_id ORDER BY r.created_at LIMIT 1
)
WHERE f.restaurant_id IS NULL
  AND f.seller_id IS NOT NULL
  AND EXISTS (SELECT 1 FROM restaurants r WHERE r.owner_user_id = f.seller_id);

CREATE INDEX IF NOT EXISTS idx_restaurants_city_status_online ON restaurants(city_id, approval_status, is_online);
CREATE INDEX IF NOT EXISTS idx_restaurants_owner ON restaurants(owner_user_id);
CREATE INDEX IF NOT EXISTS idx_food_items_restaurant ON food_items(restaurant_id, is_available);
CREATE INDEX IF NOT EXISTS idx_buyer_addresses_user ON buyer_addresses(user_id);
