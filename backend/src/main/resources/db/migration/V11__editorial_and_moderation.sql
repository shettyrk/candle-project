create table content_pages(slug text primary key,title text not null,body text not null,draft_title text not null,draft_body text not null,updated_at timestamptz not null default now());
insert into content_pages(slug,title,body,draft_title,draft_body) values('about','Our story','Glow & Wick
A candle changes the pace of a room. Our collection brings warm woods, soft florals and sculptural wax into everyday spaces.

Small-batch making
Explore fragrances individually or bring a pair together in a gift set.','Our story','Glow & Wick
A candle changes the pace of a room. Our collection brings warm woods, soft florals and sculptural wax into everyday spaces.

Small-batch making
Explore fragrances individually or bring a pair together in a gift set.');
insert into content_pages(slug,title,body,draft_title,draft_body) values('faq','Frequently asked questions','How do I track my parcel?
Open your order from your account, or revisit your guest confirmation link in the same browser. Tracking appears when the store ships your parcel.

Which payments can I use?
Checkout shows the payment methods enabled for your order. Online payments are handled by Razorpay.','Frequently asked questions','How do I track my parcel?
Open your order from your account, or revisit your guest confirmation link in the same browser. Tracking appears when the store ships your parcel.

Which payments can I use?
Checkout shows the payment methods enabled for your order. Online payments are handled by Razorpay.');
insert into content_pages(slug,title,body,draft_title,draft_body) values('shipping','Shipping policy','Delivery in India
Enter an Indian address at checkout. Your delivery method, shipping charge, discount and total are shown before you place your order.

Tracking
Find the carrier and tracking number on the order page once dispatched.','Shipping policy','Delivery in India
Enter an Indian address at checkout. Your delivery method, shipping charge, discount and total are shown before you place your order.

Tracking
Find the carrier and tracking number on the order page once dispatched.');
insert into content_pages(slug,title,body,draft_title,draft_body) values('returns','Returns and refunds','Request assistance
Open a delivered order and submit a refund request with the reason. For transit damage, contact the studio with your order number and retain the packaging.

Refund updates
The order page displays refund progress. Online refunds are confirmed when the payment provider processes them.','Returns and refunds','Request assistance
Open a delivered order and submit a refund request with the reason. For transit damage, contact the studio with your order number and retain the packaging.

Refund updates
The order page displays refund progress. Online refunds are confirmed when the payment provider processes them.');
insert into content_pages(slug,title,body,draft_title,draft_body) values('privacy','Privacy policy','Information used to fulfil orders
We store your contact details, addresses, order history and payment references to fulfil purchases and provide support. Razorpay handles online payment details.

Your account
Use your account to manage saved addresses and profile details. Contact the studio about data access or deletion.','Privacy policy','Information used to fulfil orders
We store your contact details, addresses, order history and payment references to fulfil purchases and provide support. Razorpay handles online payment details.

Your account
Use your account to manage saved addresses and profile details. Contact the studio about data access or deletion.');
insert into content_pages(slug,title,body,draft_title,draft_body) values('terms','Terms and conditions','Shop terms
Prices are displayed in Indian rupees. Checkout confirms availability and the final amount. Keep your account credentials and guest order link private.

Order support
Contact the studio with your order reference for fulfilment or billing questions.','Terms and conditions','Shop terms
Prices are displayed in Indian rupees. Checkout confirms availability and the final amount. Keep your account credentials and guest order link private.

Order support
Contact the studio with your order reference for fulfilment or billing questions.');
insert into content_pages(slug,title,body,draft_title,draft_body) values('candle-care','Candle care guide','Before lighting
Place the candle on a stable heat-resistant surface. Trim the wick to around 5 mm and remove loose debris.

While burning
Keep the flame in sight and away from curtains, drafts, children and pets. Let the vessel cool before moving it. Follow the burn limits printed on your candle.','Candle care guide','Before lighting
Place the candle on a stable heat-resistant surface. Trim the wick to around 5 mm and remove loose debris.

While burning
Keep the flame in sight and away from curtains, drafts, children and pets. Let the vessel cool before moving it. Follow the burn limits printed on your candle.');
insert into content_pages(slug,title,body,draft_title,draft_body) values('fragrance-guide','Fragrance guide','Woods and amber
Choose amber and sandalwood for a warm, rounded fragrance with a lingering woody base.

Botanicals and fruit
Rose offers a floral heart. Lavender brings herbal notes, while fig pairs leafy freshness with soft fruit.','Fragrance guide','Woods and amber
Choose amber and sandalwood for a warm, rounded fragrance with a lingering woody base.

Botanicals and fruit
Rose offers a floral heart. Lavender brings herbal notes, while fig pairs leafy freshness with soft fruit.');
alter table reviews add column moderation text not null default 'PUBLISHED' check(moderation in ('PENDING','PUBLISHED','REJECTED')),add column moderation_reason text;
alter table reviews alter column moderation set default 'PENDING';
create index reviews_published on reviews(product_id,id desc) where moderation='PUBLISHED';
create or replace view catalog as select p.id,p.slug,p.name,p.description,p.category_id,p.fragrance,p.wax_type,p.burn_time,p.weight,p.dimensions,p.compare_price,p.featured,p.active,p.seo_title,p.seo_description,p.created_at,p.updated_at,c.name category,c.slug category_slug,v.price,v.stock,v.variants,
 coalesce(img.images,'[]'::jsonb) images,img.images->>0 image,coalesce(r.rating,0) rating,coalesce(s.sold,0) sold
 from products p join categories c on c.id=p.category_id
 join lateral(select min(price) price,sum(i.stock-i.reserved) stock,jsonb_agg(jsonb_build_object('id',v.id,'name',v.name,'price',v.price,'stock',i.stock-i.reserved) order by v.price,v.id) variants from product_variants v join inventory i on i.variant_id=v.id where v.product_id=p.id and v.active) v on true
 left join lateral(select jsonb_agg(url order by position,id) images from product_images where product_id=p.id) img on true
 left join lateral(select avg(rating) rating from reviews where product_id=p.id and moderation='PUBLISHED') r on true
 left join lateral(select sum(oi.quantity) sold from order_items oi join product_variants v on v.id=oi.variant_id join orders o on o.id=oi.order_id where v.product_id=p.id and o.status in ('PAID','CONFIRMED','PROCESSING','SHIPPED','OUT_FOR_DELIVERY','DELIVERED')) s on true;
