create table studio_settings(id integer primary key check(id=1),store_name text not null,hero_heading text not null,hero_subheading text not null,hero_image text not null,email_subject text not null,email_body text not null);
insert into studio_settings values (1,'Glow & Wick','A little light.','A slower life.','/images/hero.webp','Glow & Wick · order update','Your order {order} is now {status}. Open your order history for details.');
create table cod_reimbursements(order_id uuid primary key references orders,reference text unique not null,recorded_by bigint not null references users,created_at timestamptz default now());
create index review_listing on reviews(product_id,id desc);
create index order_items_variant on order_items(variant_id);
create index order_customer on orders(user_id,created_at desc);
