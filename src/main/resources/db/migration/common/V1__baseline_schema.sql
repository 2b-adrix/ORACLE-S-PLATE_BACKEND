-- Baseline schema matching pre-existing Supabase / Hibernate tables (non-destructive)

CREATE TABLE IF NOT EXISTS users (
    id VARCHAR(255) PRIMARY KEY,
    name VARCHAR(255),
    email VARCHAR(255) UNIQUE,
    password VARCHAR(255),
    role VARCHAR(255),
    profile_image VARCHAR(255),
    status VARCHAR(255)
);

CREATE TABLE IF NOT EXISTS food_items (
    id VARCHAR(255) PRIMARY KEY,
    name VARCHAR(255),
    description VARCHAR(255),
    price DOUBLE PRECISION,
    image_url VARCHAR(255),
    seller_id VARCHAR(255),
    category VARCHAR(255),
    rating REAL,
    review_count INTEGER
);

CREATE TABLE IF NOT EXISTS cart_items (
    id VARCHAR(255) PRIMARY KEY,
    user_id VARCHAR(255),
    food_item_id VARCHAR(255),
    name VARCHAR(255),
    price DOUBLE PRECISION,
    image_url VARCHAR(255),
    quantity INTEGER,
    seller_id VARCHAR(255)
);

CREATE TABLE IF NOT EXISTS orders (
    id VARCHAR(255) PRIMARY KEY,
    user_id VARCHAR(255),
    user_name VARCHAR(255),
    total_amount DOUBLE PRECISION,
    address VARCHAR(255),
    payment_method VARCHAR(255),
    status VARCHAR(255),
    timestamp BIGINT,
    delivery_person_id VARCHAR(255)
);

CREATE TABLE IF NOT EXISTS order_items (
    id VARCHAR(255) PRIMARY KEY,
    food_item_id VARCHAR(255),
    name VARCHAR(255),
    quantity INTEGER,
    price DOUBLE PRECISION,
    image_url VARCHAR(255),
    seller_id VARCHAR(255),
    order_id VARCHAR(255)
);

CREATE TABLE IF NOT EXISTS reviews (
    id VARCHAR(255) PRIMARY KEY,
    food_item_id VARCHAR(255),
    user_id VARCHAR(255),
    user_name VARCHAR(255),
    rating REAL,
    comment VARCHAR(255),
    timestamp BIGINT
);
