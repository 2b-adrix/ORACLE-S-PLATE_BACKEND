-- PostgreSQL-specific partial unique index preventing duplicate active delivery assignments per order
CREATE UNIQUE INDEX IF NOT EXISTS uq_active_accepted_assignment
    ON delivery_assignments(order_id)
    WHERE status = 'ACCEPTED';
