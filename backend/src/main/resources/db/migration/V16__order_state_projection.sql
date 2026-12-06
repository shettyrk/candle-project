alter table shipments add column tracking_url text;
create view order_states as
 select o.id,
 case when o.stock_state='SOLD' then 'COMPLETED' when o.stock_state='RELEASED' then 'CANCELLED'
 when o.status='CONFIRMED' then 'CONFIRMED' when o.status in ('PROCESSING','SHIPPED','OUT_FOR_DELIVERY') then 'PROCESSING'
 else 'CREATED' end order_status,
 case when r.status='PROCESSED' then 'REFUNDED'
 when exists(select 1 from partial_refunds pr where pr.order_id=o.id and pr.status='PROCESSED') then 'PARTIALLY_REFUNDED'
 when pay.status='CAPTURED' or (o.payment_method='COD' and o.stock_state='SOLD') then 'PAID'
 when pay.status='AUTHORIZED' then 'AUTHORIZED' when pay.status='ATTEMPT_FAILED' then 'FAILED' else 'PENDING' end payment_status,
 case when o.stock_state='SOLD' then 'DELIVERED' when o.status='OUT_FOR_DELIVERY' then 'OUT_FOR_DELIVERY'
 when s.order_id is not null then 'SHIPPED' when o.status='PROCESSING' then 'PACKING' else 'UNFULFILLED' end fulfillment_status
 from orders o left join payments pay on pay.order_id=o.id left join refunds r on r.order_id=o.id left join shipments s on s.order_id=o.id;
