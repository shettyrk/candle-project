alter table contact_messages add column topic text not null default 'GENERAL'
 check(topic in ('GENERAL','WEDDING','CORPORATE','BULK','ORDER_SUPPORT')),
 add column status text not null default 'OPEN' check(status in ('OPEN','IN_PROGRESS','CLOSED')),
 add column admin_notes text not null default '',add column updated_at timestamptz not null default now();
create index contact_messages_status_created on contact_messages(status,created_at desc);
