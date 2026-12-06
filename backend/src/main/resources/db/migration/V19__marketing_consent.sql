alter table newsletter_subscribers add column confirmed_at timestamptz, add column token uuid unique not null default gen_random_uuid(), add column reminders boolean not null default false;
alter table carts add column touched_at timestamptz not null default now();
create function touch_bag() returns trigger language plpgsql as $$
begin
 if tg_op='DELETE' then update carts set touched_at=clock_timestamp() where id=old.cart_id;
 else update carts set touched_at=clock_timestamp() where id=new.cart_id; end if;
 return null;
end $$;
create trigger bag_changed after insert or update or delete on cart_items for each row execute function touch_bag();
create table marketing_campaigns(id bigserial primary key,name text not null,subject text not null,body text not null,send_at timestamptz not null,active boolean not null default false,queued_at timestamptz,created_at timestamptz not null default now());
create table marketing_deliveries(id bigserial primary key,subscriber_id bigint not null references newsletter_subscribers on delete cascade,kind text not null check(kind in ('CONFIRM','CAMPAIGN','REMINDER')),source text not null,campaign_id bigint references marketing_campaigns,cart_id bigint references carts,cart_updated timestamptz,attempts int not null default 0,retry_at timestamptz not null default now(),sent_at timestamptz,unique(subscriber_id,kind,source));
create index marketing_due on marketing_deliveries(retry_at,id) where sent_at is null;
