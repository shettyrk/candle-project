alter table reviews add column title varchar(150) not null default '';
create table review_reports (
    review_id bigint not null references reviews on delete cascade,
    reporter_id bigint not null references users,
    reason varchar(1000) not null,
    created_at timestamptz not null default now(),
    resolved_at timestamptz,
    primary key(review_id, reporter_id)
);
create index open_review_reports on review_reports(review_id) where resolved_at is null;
