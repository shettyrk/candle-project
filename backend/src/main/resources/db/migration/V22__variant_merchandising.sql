alter table product_variants
    add column size_label varchar(100),
    add column weight_label varchar(100),
    add column original_price numeric(12,2) check(original_price>=0),
    add column cost_price numeric(12,2) check(cost_price>=0),
    add column image_url text;

create or replace view catalog as select p.id,p.slug,p.name,p.description,p.category_id,p.fragrance,p.wax_type,p.burn_time,p.weight,p.dimensions,p.compare_price,p.featured,p.active,p.seo_title,p.seo_description,p.created_at,p.updated_at,c.name category,c.slug category_slug,v.price,v.stock,v.variants,
 coalesce(img.images,'[]'::jsonb) images,img.images->>0 image,coalesce(r.rating,0) rating,coalesce(s.sold,0) sold
 from products p join categories c on c.id=p.category_id
 join lateral(select min(price) price,sum(i.stock-i.reserved) stock,jsonb_agg(jsonb_build_object('id',v.id,'name',v.name,'price',v.price,'sku',v.sku,'size',v.size_label,'weight',v.weight_label,'originalPrice',v.original_price,'image',v.image_url,'stock',i.stock-i.reserved) order by v.price,v.id) variants from product_variants v join inventory i on i.variant_id=v.id where v.product_id=p.id and v.active) v on true
 left join lateral(select jsonb_agg(url order by position,id) images from product_images where product_id=p.id) img on true
 left join lateral(select avg(rating) rating from reviews where product_id=p.id and moderation='PUBLISHED') r on true
 left join lateral(select sum(oi.quantity) sold from order_items oi join product_variants v on v.id=oi.variant_id join orders o on o.id=oi.order_id where v.product_id=p.id and o.status in ('PAID','CONFIRMED','PROCESSING','SHIPPED','OUT_FOR_DELIVERY','DELIVERED')) s on true;
