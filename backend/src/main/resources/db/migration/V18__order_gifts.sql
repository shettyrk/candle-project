alter table checkout_settings add column gift_wrap_fee numeric(12,2) not null default 0 check(gift_wrap_fee>=0);
alter table orders add column gift_wrapped boolean not null default false,add column gift_wrap_fee numeric(12,2) not null default 0 check(gift_wrap_fee>=0),add column gift_message varchar(300) not null default '';
