CREATE TABLE checkout_settings (
 id integer PRIMARY KEY CHECK(id=1), cod_enabled boolean NOT NULL DEFAULT true,
 free_shipping_threshold numeric(12,2) NOT NULL DEFAULT 1499 CHECK(free_shipping_threshold>=0),
 standard_fee numeric(12,2) NOT NULL DEFAULT 79 CHECK(standard_fee>=0),
 express_fee numeric(12,2) NOT NULL DEFAULT 149 CHECK(express_fee>=0),
 tax_rate numeric(6,3) NOT NULL DEFAULT 0 CHECK(tax_rate BETWEEN 0 AND 100)
);
INSERT INTO checkout_settings(id) VALUES (1);
CREATE TABLE coupons (
 id bigserial PRIMARY KEY, code varchar(32) UNIQUE NOT NULL, type text NOT NULL CHECK(type IN ('FIXED','PERCENT')),
 value numeric(12,2) NOT NULL CHECK(value>0 AND (type='FIXED' OR value<=100)), min_order numeric(12,2) NOT NULL DEFAULT 0 CHECK(min_order>=0),
 max_discount numeric(12,2) CHECK(max_discount>=0), expires_at timestamptz, usage_limit int CHECK(usage_limit>0),
 category_id bigint REFERENCES categories(id), active boolean NOT NULL DEFAULT true, created_at timestamptz NOT NULL DEFAULT now()
);
CREATE TABLE orders (
 id uuid PRIMARY KEY, user_id bigint REFERENCES users(id), owner_key text NOT NULL, idempotency_key uuid NOT NULL, request_hash text NOT NULL,
 email text NOT NULL, status text NOT NULL CHECK(status IN ('CREATED','PAYMENT_PENDING','PAID','CONFIRMED','PROCESSING','SHIPPED','OUT_FOR_DELIVERY','DELIVERED','CANCELLED','REFUND_INITIATED','REFUNDED')),
 payment_method text NOT NULL CHECK(payment_method IN ('COD','RAZORPAY')), delivery_method text NOT NULL,
 shipping_address jsonb NOT NULL, billing_address jsonb NOT NULL, coupon_id bigint REFERENCES coupons(id),
 subtotal numeric(12,2) NOT NULL, discount numeric(12,2) NOT NULL, shipping numeric(12,2) NOT NULL, tax numeric(12,2) NOT NULL, total numeric(12,2) NOT NULL CHECK(total>=0),
 currency char(3) NOT NULL DEFAULT 'INR', stock_state text NOT NULL CHECK(stock_state IN ('RESERVED','SOLD','RELEASED')),
 expires_at timestamptz, created_at timestamptz NOT NULL DEFAULT now(), updated_at timestamptz NOT NULL DEFAULT now(), UNIQUE(owner_key,idempotency_key)
);
CREATE INDEX orders_owner_created ON orders(owner_key,created_at DESC);
CREATE INDEX orders_expiry ON orders(expires_at) WHERE status='PAYMENT_PENDING';
CREATE INDEX orders_status_created ON orders(status,created_at DESC);
CREATE TABLE order_items (
 id bigserial PRIMARY KEY, order_id uuid NOT NULL REFERENCES orders(id), variant_id bigint NOT NULL REFERENCES product_variants(id),
 name text NOT NULL, variant_name text NOT NULL, quantity int NOT NULL CHECK(quantity>0), price numeric(12,2) NOT NULL CHECK(price>=0), UNIQUE(order_id,variant_id)
);
CREATE TABLE inventory_transactions (
 id bigserial PRIMARY KEY, variant_id bigint NOT NULL REFERENCES product_variants(id), order_id uuid REFERENCES orders(id),
 stock_delta int NOT NULL DEFAULT 0, reserved_delta int NOT NULL DEFAULT 0, reason text NOT NULL, created_at timestamptz NOT NULL DEFAULT now()
);
CREATE INDEX inventory_history ON inventory_transactions(variant_id,created_at DESC);
CREATE TABLE coupon_usage (
 order_id uuid PRIMARY KEY REFERENCES orders(id), coupon_id bigint NOT NULL REFERENCES coupons(id), created_at timestamptz NOT NULL DEFAULT now()
);
CREATE INDEX coupon_usage_lookup ON coupon_usage(coupon_id);
CREATE TABLE payments (
 id bigserial PRIMARY KEY, order_id uuid NOT NULL UNIQUE REFERENCES orders(id), gateway_order_id text UNIQUE NOT NULL,
 gateway_payment_id text UNIQUE, amount numeric(12,2) NOT NULL, currency char(3) NOT NULL, status text NOT NULL DEFAULT 'CREATED', updated_at timestamptz NOT NULL DEFAULT now()
);
CREATE TABLE payment_events(event_id varchar(255) PRIMARY KEY, received_at timestamptz NOT NULL DEFAULT now());
CREATE TABLE shipments (
 order_id uuid PRIMARY KEY REFERENCES orders(id), tracking_number text NOT NULL, carrier text NOT NULL, created_at timestamptz NOT NULL DEFAULT now()
);
CREATE TABLE refunds (
 id uuid PRIMARY KEY, order_id uuid NOT NULL UNIQUE REFERENCES orders(id), reason text NOT NULL, status text NOT NULL, gateway_id text UNIQUE,
 created_at timestamptz NOT NULL DEFAULT now(), updated_at timestamptz NOT NULL DEFAULT now()
);
CREATE TABLE notifications (
 id bigserial PRIMARY KEY, order_id uuid NOT NULL REFERENCES orders(id), email text NOT NULL, status text NOT NULL, attempts integer NOT NULL DEFAULT 0,
 next_attempt timestamptz NOT NULL DEFAULT now(), sent_at timestamptz, created_at timestamptz NOT NULL DEFAULT now(), UNIQUE(order_id,status)
);
CREATE INDEX notifications_pending ON notifications(next_attempt) WHERE sent_at IS NULL;
INSERT INTO coupons(code,type,value,min_order,max_discount) VALUES ('GLOW10','PERCENT',10,999,300);
