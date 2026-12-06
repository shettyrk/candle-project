create table delivery_zones(prefix varchar(6) primary key check(prefix ~ '^[1-9][0-9]{0,5}$'),enabled boolean not null,estimate text not null);
insert into delivery_zones select n::text,true,'Standard delivery in 4–7 working days.' from generate_series(1,8) n;
alter table product_variants add column active boolean not null default true;
create or replace view catalog as select p.*,c.name category,c.slug category_slug,v.price,v.stock,v.variants,
 coalesce(img.images,'[]'::jsonb) images,img.images->>0 image,coalesce(r.rating,0) rating,coalesce(s.sold,0) sold
 from products p join categories c on c.id=p.category_id
 join lateral(select min(price) price,sum(i.stock-i.reserved) stock,jsonb_agg(jsonb_build_object('id',v.id,'name',v.name,'price',v.price,'stock',i.stock-i.reserved) order by v.price,v.id) variants from product_variants v join inventory i on i.variant_id=v.id where v.product_id=p.id and v.active) v on true
 left join lateral(select jsonb_agg(url order by position,id) images from product_images where product_id=p.id) img on true
 left join lateral(select avg(rating) rating from reviews where product_id=p.id) r on true
 left join lateral(select sum(oi.quantity) sold from order_items oi join product_variants v on v.id=oi.variant_id join orders o on o.id=oi.order_id where v.product_id=p.id and o.status in ('PAID','CONFIRMED','PROCESSING','SHIPPED','OUT_FOR_DELIVERY','DELIVERED')) s on true;
insert into product_images(product_id,url,position) select product_id,replace(url,'.webp','-detail.webp'),1 from product_images where position=0 and product_id between 1 and 8;
