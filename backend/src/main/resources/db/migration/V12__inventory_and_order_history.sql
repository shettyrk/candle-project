create sequence variant_sku_seq;
alter table product_variants add column sku text not null default ('GW-'||nextval('variant_sku_seq')) unique;
alter table inventory add column low_stock_threshold integer not null default 5 check(low_stock_threshold>=0);
alter table inventory_transactions add column actor_id bigint references users, add column previous_stock integer, add column new_stock integer;
alter table order_items add column sku_snapshot text, add column image_snapshot text;
create function snapshot_order_variant() returns trigger language plpgsql as $$
begin
 select v.sku,(select i.url from product_images i where i.product_id=v.product_id order by i.position,i.id limit 1)
 into new.sku_snapshot,new.image_snapshot from product_variants v where v.id=new.variant_id;
 return new;
end $$;
create trigger order_variant_details before insert on order_items for each row execute function snapshot_order_variant();
create table order_status_history(id bigserial primary key,order_id uuid not null references orders,status text not null,created_at timestamptz not null default now());
create index order_timeline on order_status_history(order_id,id);
insert into order_status_history(order_id,status,created_at) select order_id,status,created_at from notifications order by created_at,id;
create function record_order_history() returns trigger language plpgsql as $$
begin
 if tg_op='INSERT' or new.status is distinct from old.status then insert into order_status_history(order_id,status) values(new.id,new.status); end if;
 return new;
end $$;
create trigger order_status_changed after insert or update of status on orders for each row execute function record_order_history();
