create table customizable_products(product_id bigint primary key references products);
alter table cart_items add column id bigserial unique;
alter table cart_items add column inscription varchar(60) not null default '';
alter table cart_items drop constraint cart_items_pkey;
alter table cart_items add primary key(cart_id,variant_id,inscription);
alter table order_items add column inscription varchar(60) not null default '';
alter table order_items drop constraint order_items_order_id_variant_id_key;
alter table order_items add unique(order_id,variant_id,inscription);
insert into products(slug,name,description,category_id,fragrance,wax_type,burn_time,weight,dimensions)
select 'your-words-in-wax','Your Words in Wax','A rose candle finished with a personalized label for a wedding, anniversary or thank-you gift.',id,'Rose · Vanilla','Soy wax','40 hours','200 g','8 × 9 cm' from categories where slug='gifts';
insert into customizable_products select id from products where slug='your-words-in-wax';
insert into product_variants(product_id,name,price) select id,'Personalized label',1490 from products where slug='your-words-in-wax';
insert into inventory(variant_id,stock) select v.id,24 from product_variants v join customizable_products c on c.product_id=v.product_id;
insert into product_images(product_id,url,position) select product_id,'/images/rose.webp',0 from customizable_products;
insert into product_images(product_id,url,position) select product_id,'/images/rose-detail.webp',1 from customizable_products;
