create table if not exists blocked_user (
    user_id varchar(64) primary key,
    user_name varchar(255),
    reason varchar(500),
    blocked_by varchar(64),
    blocked_at timestamp not null default now()
);
