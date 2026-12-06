create table partial_refunds(
 id uuid primary key,order_id uuid not null references orders,amount numeric(12,2) not null check(amount>0),
 reason text not null,actor_id bigint not null references users,status text not null default 'REQUESTED'
 check(status in ('REQUESTED','SUBMITTED','PROCESSED','FAILED')),gateway_id text unique,
 created_at timestamptz not null default now(),updated_at timestamptz not null default now()
);
create index partial_refunds_order_status on partial_refunds(order_id,status);
alter table refunds add column amount numeric(12,2);
update refunds r set amount=o.total from orders o where r.order_id=o.id;
create function refund_remainder() returns trigger language plpgsql as $$
begin
 select o.total-coalesce((select sum(p.amount) from partial_refunds p where p.order_id=o.id and p.status='PROCESSED'),0)
 into new.amount from orders o where o.id=new.order_id;
 return new;
end $$;
create trigger refund_value before insert on refunds for each row execute function refund_remainder();
alter table refunds alter column amount set not null;
alter table refunds add check(amount>=0);
