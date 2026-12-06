insert into categories(name,slug) values ('Signature Scents','signature'),('Botanical Candles','botanical'),('Sculptural Candles','sculptural'),('Gift Sets','gifts'),('Celebrations','celebrations'),('Festival Collection','festival');
insert into products(slug,name,description,category_id,fragrance,wax_type,burn_time,weight,dimensions,compare_price,featured) values
('amber-afterglow','Amber Afterglow','Soft amber and sandalwood settle into warm vanilla. Hand-poured in small batches for quiet evenings.',1,'Amber · Sandalwood · Vanilla','Soy wax','40 hours','200 g','8 × 9 cm',1490,true),
('rose-noir','Rose Noir','Velvety rose petals meet black tea and a touch of cedar in a delicately floral pour.',2,'Rose · Black tea · Cedar','Soy wax','40 hours','200 g','8 × 9 cm',null,true),
('wild-fig','Wild Fig','Green fig leaf, ripe fruit and pale woods give this candle its sunlit garden scent.',1,'Fig · Green leaf · Musk','Soy wax','45 hours','220 g','8 × 10 cm',null,true),
('lavender-dusk','Lavender Dusk','A lavender-led blend with herbal sage and a soft base of cedar.',2,'Lavender · Sage · Cedar','Soy wax','40 hours','200 g','8 × 9 cm',1290,true),
('the-ritual-set','The Ritual Gift Set','A curated pair of hand-poured candles, wrapped together for thoughtful gifting.',4,'Amber · Rose','Soy wax','2 × 25 hours','2 × 120 g','18 × 12 cm',null,false),
('forma-pillar','Forma Pillar','A sculptural ivory wax form with a cotton wick. Display on a heat-resistant tray.',3,'Unscented','Plant wax','12 hours','180 g','7 × 10 cm',null,false),
('birthday-wish','Birthday Wish','A celebratory candle with a gentle vanilla fragrance.',5,'Vanilla','Soy wax','25 hours','120 g','6 × 8 cm',null,false),
('festival-of-light','Festival of Light','A festive blend of amber, spice and warm sandalwood.',6,'Amber · Spice','Soy wax','40 hours','200 g','8 × 9 cm',null,false);
insert into product_variants(product_id,name,price) select id,'Classic', (array[1190,990,1390,1090,1890,790,690,1190])[id::int] from products;
insert into product_variants(product_id,name,price) select id,'Large',1590 from products where id in (1,2,3,4);
insert into inventory(variant_id,stock) select id,24 from product_variants;
insert into product_images(product_id,url,position) select id,'/images/'||(array['amber','rose','fig','lavender','gift','sculpture','rose','amber'])[id::int]||'.webp',0 from products;
