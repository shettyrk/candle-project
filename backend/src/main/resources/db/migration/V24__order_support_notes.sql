create table order_support_notes (
    id bigserial primary key,
    order_id uuid not null references orders,
    actor_id bigint not null references users,
    body varchar(1500) not null check(length(trim(body))>0),
    created_at timestamptz not null default now()
);
create index order_support_notes_order on order_support_notes(order_id,id);
