create table product_specifications(
 product_id bigint not null references products, attribute varchar(60) not null, value text not null,
 primary key(product_id,attribute)
);
alter table product_images add column alt_text varchar(200) not null default '';
