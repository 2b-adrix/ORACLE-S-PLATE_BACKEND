-- Delivery OTP security hardening: OTP creation timestamp, last generated timestamp, failed attempt counter, and regeneration counter
ALTER TABLE orders ADD COLUMN IF NOT EXISTS delivery_otp_created_at TIMESTAMP WITH TIME ZONE;
ALTER TABLE orders ADD COLUMN IF NOT EXISTS delivery_otp_failed_attempts INTEGER DEFAULT 0;
ALTER TABLE orders ADD COLUMN IF NOT EXISTS delivery_otp_last_generated_at TIMESTAMP WITH TIME ZONE;
ALTER TABLE orders ADD COLUMN IF NOT EXISTS delivery_otp_regeneration_count INTEGER DEFAULT 0;
