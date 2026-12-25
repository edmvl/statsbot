create table if not exists blacklist_entry (
    id bigserial primary key,
    target_user_id varchar(64),
    phone varchar(32),
    car_number varchar(32),
    feedback_id bigint not null,
    created_by varchar(64),
    created_at timestamp not null default now(),
    constraint uq_blacklist_feedback unique (feedback_id)
);

create index if not exists idx_blacklist_target_user on blacklist_entry (target_user_id);
create index if not exists idx_blacklist_phone on blacklist_entry (phone);
create index if not exists idx_blacklist_car_number on blacklist_entry (car_number);
