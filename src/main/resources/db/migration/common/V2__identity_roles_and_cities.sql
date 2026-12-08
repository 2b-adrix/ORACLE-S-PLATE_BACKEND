-- Identity evolution, multi-role authorization, refresh tokens, and initial cities

ALTER TABLE users ADD COLUMN IF NOT EXISTS phone VARCHAR(32);
ALTER TABLE users ADD COLUMN IF NOT EXISTS account_status VARCHAR(32) DEFAULT 'ACTIVE';
ALTER TABLE users ADD COLUMN IF NOT EXISTS created_at TIMESTAMP WITH TIME ZONE DEFAULT CURRENT_TIMESTAMP;
ALTER TABLE users ADD COLUMN IF NOT EXISTS updated_at TIMESTAMP WITH TIME ZONE DEFAULT CURRENT_TIMESTAMP;

UPDATE users
SET account_status = CASE
    WHEN LOWER(COALESCE(status, '')) = 'suspended' THEN 'SUSPENDED'
    WHEN LOWER(COALESCE(status, '')) = 'deactivated' THEN 'DEACTIVATED'
    ELSE 'ACTIVE'
END
WHERE account_status IS NULL;

CREATE TABLE IF NOT EXISTS cities (
    id VARCHAR(255) PRIMARY KEY,
    name VARCHAR(120) NOT NULL UNIQUE,
    state VARCHAR(120) NOT NULL,
    country VARCHAR(120) NOT NULL DEFAULT 'India',
    center_lat DOUBLE PRECISION NOT NULL,
    center_lng DOUBLE PRECISION NOT NULL,
    is_active BOOLEAN NOT NULL DEFAULT TRUE,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE TABLE IF NOT EXISTS service_zones (
    id VARCHAR(255) PRIMARY KEY,
    city_id VARCHAR(255) NOT NULL REFERENCES cities(id),
    name VARCHAR(120) NOT NULL,
    center_lat DOUBLE PRECISION NOT NULL,
    center_lng DOUBLE PRECISION NOT NULL,
    radius_km DOUBLE PRECISION NOT NULL DEFAULT 10.0,
    is_active BOOLEAN NOT NULL DEFAULT TRUE
);

INSERT INTO cities (id, name, state, country, center_lat, center_lng, is_active)
SELECT 'city-gangrar', 'Gangrar', 'Rajasthan', 'India', 25.0488, 74.6226, TRUE
WHERE NOT EXISTS (SELECT 1 FROM cities WHERE LOWER(name) = 'gangrar');

INSERT INTO cities (id, name, state, country, center_lat, center_lng, is_active)
SELECT 'city-chittorgarh', 'Chittorgarh', 'Rajasthan', 'India', 24.8887, 74.6269, TRUE
WHERE NOT EXISTS (SELECT 1 FROM cities WHERE LOWER(name) = 'chittorgarh');

INSERT INTO cities (id, name, state, country, center_lat, center_lng, is_active)
SELECT 'city-udaipur', 'Udaipur', 'Rajasthan', 'India', 24.5854, 73.7125, TRUE
WHERE NOT EXISTS (SELECT 1 FROM cities WHERE LOWER(name) = 'udaipur');

CREATE TABLE IF NOT EXISTS user_roles (
    id VARCHAR(255) PRIMARY KEY,
    user_id VARCHAR(255) NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    role VARCHAR(32) NOT NULL,
    approval_status VARCHAR(32) NOT NULL DEFAULT 'APPROVED',
    approved_by VARCHAR(255),
    approved_at TIMESTAMP WITH TIME ZONE,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT uq_user_role UNIQUE (user_id, role)
);

-- Backfill user_roles from legacy users.role & users.status
INSERT INTO user_roles (id, user_id, role, approval_status)
SELECT
    CONCAT('role-', u.id, '-', UPPER(COALESCE(NULLIF(TRIM(u.role), ''), 'BUYER'))),
    u.id,
    CASE
        WHEN LOWER(COALESCE(u.role, '')) LIKE '%admin%' THEN 'ADMIN'
        WHEN LOWER(COALESCE(u.role, '')) LIKE '%seller%' THEN 'SELLER'
        WHEN LOWER(COALESCE(u.role, '')) LIKE '%delivery%' THEN 'DELIVERY'
        ELSE 'BUYER'
    END,
    CASE
        WHEN LOWER(COALESCE(u.status, '')) = 'pending' OR LOWER(COALESCE(u.role, '')) = 'seller_pending' THEN 'PENDING'
        WHEN LOWER(COALESCE(u.status, '')) = 'rejected' THEN 'REJECTED'
        ELSE 'APPROVED'
    END
FROM users u
WHERE NOT EXISTS (
    SELECT 1 FROM user_roles ur WHERE ur.user_id = u.id
);

CREATE TABLE IF NOT EXISTS buyer_profiles (
    user_id VARCHAR(255) PRIMARY KEY REFERENCES users(id) ON DELETE CASCADE,
    default_city_id VARCHAR(255) REFERENCES cities(id),
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE TABLE IF NOT EXISTS seller_profiles (
    user_id VARCHAR(255) PRIMARY KEY REFERENCES users(id) ON DELETE CASCADE,
    business_name VARCHAR(255),
    gst_number VARCHAR(64),
    pan_number VARCHAR(32),
    bank_account_masked VARCHAR(64),
    ifsc_code VARCHAR(32),
    razorpay_linked_account_id VARCHAR(128),
    kyc_status VARCHAR(32) NOT NULL DEFAULT 'PENDING',
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE TABLE IF NOT EXISTS delivery_profiles (
    user_id VARCHAR(255) PRIMARY KEY REFERENCES users(id) ON DELETE CASCADE,
    partner_code VARCHAR(64) UNIQUE,
    city_id VARCHAR(255) REFERENCES cities(id),
    vehicle_type VARCHAR(64),
    vehicle_number VARCHAR(64),
    license_number VARCHAR(64),
    kyc_status VARCHAR(32) NOT NULL DEFAULT 'PENDING',
    is_online BOOLEAN NOT NULL DEFAULT FALSE,
    current_lat DOUBLE PRECISION,
    current_lng DOUBLE PRECISION,
    last_location_at TIMESTAMP WITH TIME ZONE,
    razorpayx_fund_account_id VARCHAR(128),
    rating REAL NOT NULL DEFAULT 5.0,
    total_deliveries INTEGER NOT NULL DEFAULT 0,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE TABLE IF NOT EXISTS admin_profiles (
    user_id VARCHAR(255) PRIMARY KEY REFERENCES users(id) ON DELETE CASCADE,
    admin_level VARCHAR(32) NOT NULL DEFAULT 'OPS_ADMIN',
    permissions_json TEXT,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE TABLE IF NOT EXISTS refresh_tokens (
    id VARCHAR(255) PRIMARY KEY,
    user_id VARCHAR(255) NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    token_hash VARCHAR(128) NOT NULL UNIQUE,
    device_info VARCHAR(255),
    expires_at TIMESTAMP WITH TIME ZONE NOT NULL,
    revoked_at TIMESTAMP WITH TIME ZONE,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE INDEX IF NOT EXISTS idx_user_roles_user_id ON user_roles(user_id);
CREATE INDEX IF NOT EXISTS idx_refresh_tokens_user_id ON refresh_tokens(user_id);
CREATE INDEX IF NOT EXISTS idx_delivery_profiles_city_online ON delivery_profiles(city_id, is_online);
