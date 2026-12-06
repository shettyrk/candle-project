create table users (
 id bigserial primary key, email varchar(254) not null unique, name varchar(100) not null,
 password_hash text not null, active boolean not null default true, security_version int not null default 0,
 support_notes text not null default '', created_at timestamptz not null default now(), updated_at timestamptz not null default now()
);
create table roles(id smallserial primary key,name text unique not null);
insert into roles(name) values ('CUSTOMER'),('ADMIN');
create table user_roles(user_id bigint references users,role_id smallint references roles, primary key(user_id,role_id));
create table auth_tokens(token_hash char(64) primary key, user_id bigint not null references users, purpose text not null, family uuid not null, expires_at timestamptz not null, consumed boolean not null default false);
create index auth_tokens_user on auth_tokens(user_id);
create table addresses(id bigserial primary key,user_id bigint not null references users,name text not null,line1 text not null,line2 text not null default '',city text not null,state text not null,pin varchar(6) not null,phone text not null,country char(2) not null default 'IN',created_at timestamptz default now());
create table categories(id bigserial primary key,name text unique not null,slug text unique not null);
create table products(id bigserial primary key,slug text unique not null,name text not null,description text not null,category_id bigint not null references categories,fragrance text not null,wax_type text not null,burn_time text not null,weight text not null,dimensions text not null,compare_price numeric(12,2) check(compare_price>=0),featured boolean not null default false,active boolean not null default true,seo_title text,seo_description text,created_at timestamptz not null default now(),updated_at timestamptz not null default now());
create index products_category on products(category_id,active);
create table product_images(id bigserial primary key,product_id bigint not null references products,url text not null,position int not null);
create index images_by_product on product_images(product_id,position);
create table product_variants(id bigserial primary key,product_id bigint not null references products,name text not null,price numeric(12,2) check(price>0) not null,unique(product_id,name));
create table inventory(variant_id bigint primary key references product_variants,stock int not null check(stock>=0),reserved int not null default 0 check(reserved between 0 and stock));
create table carts(id bigserial primary key,owner_key text not null unique,created_at timestamptz default now());
create table cart_items(cart_id bigint references carts,variant_id bigint references product_variants,quantity int not null check(quantity between 1 and 99),primary key(cart_id,variant_id));
create table wishlists(id bigserial primary key,owner_key text not null unique);
create table wishlist_items(wishlist_id bigint references wishlists,product_id bigint references products,primary key(wishlist_id,product_id));
create table reviews(id bigserial primary key,product_id bigint not null references products,user_id bigint not null references users,rating int not null check(rating between 1 and 5),comment text not null,created_at timestamptz default now(),unique(product_id,user_id));
create table newsletter_subscribers(id bigserial primary key,email text unique not null,created_at timestamptz default now());
create table contact_messages(id bigserial primary key,name text not null,email text not null,message text not null,created_at timestamptz default now());
create table audit_logs(id bigserial primary key,actor_id bigint references users,action text not null,resource text not null,created_at timestamptz default now());
