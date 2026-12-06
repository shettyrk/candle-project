alter table categories add column description text not null default '',add column image text,add column display_order integer not null default 0,add column active boolean not null default true;
alter table collections add column banner text,add column starts_on date,add column ends_on date,add column featured boolean not null default false,add check(ends_on is null or starts_on is null or ends_on>=starts_on);
create view published_collections as select * from collections where active and (starts_on is null or starts_on<=(now() at time zone 'Asia/Kolkata')::date) and (ends_on is null or ends_on>=(now() at time zone 'Asia/Kolkata')::date);
create table product_terms(id bigserial primary key,kind text not null check(kind in ('FAMILY','TAG')),name varchar(100) not null,unique(kind,name));
create table product_term_links(product_id bigint not null references products,term_id bigint not null references product_terms on delete cascade,primary key(product_id,term_id));
create index term_links_by_term on product_term_links(term_id,product_id);
