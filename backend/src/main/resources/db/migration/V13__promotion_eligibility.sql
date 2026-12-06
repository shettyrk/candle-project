alter table coupons drop constraint coupons_type_check;
alter table coupons add constraint coupons_type_check check(type in ('PERCENT','FIXED','FREE_SHIPPING'));
alter table coupons add column starts_at timestamptz, add column per_customer_limit int check(per_customer_limit>0),
 add column first_order boolean not null default false, add column product_id bigint references products,
 add column collection_id bigint references collections, add constraint coupon_window check(starts_at is null or expires_at is null or starts_at<expires_at);
alter table orders add column coupon_code_snapshot text;
update orders o set coupon_code_snapshot=c.code from coupons c where o.coupon_id=c.id;
