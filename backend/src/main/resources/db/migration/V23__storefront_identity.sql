alter table studio_settings
    add column contact_email varchar(254) not null default '',
    add column contact_phone varchar(32) not null default '',
    add column business_address varchar(500) not null default '',
    add column announcement varchar(180) not null default '',
    add column instagram_url varchar(500) not null default '',
    add column logo_url varchar(500) not null default '',
    add column footer_copy varchar(300) not null default 'Handcrafted candles for everyday rituals.';
