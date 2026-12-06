create table payment_attempts (
  gateway_payment_id text primary key,
  payment_id bigint not null references payments(id),
  status text not null check (status in ('FAILED','CAPTURED')),
  updated_at timestamptz not null default now()
);
create index payment_attempts_payment on payment_attempts(payment_id);
alter table checkout_settings add column online_enabled boolean not null default true;
