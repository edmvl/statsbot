-- Браки в чате: кто с кем, дата заключения и расторжения.
create table if not exists marriage (
    id bigserial primary key,
    chat_id varchar(64) not null,
    user1_id varchar(64) not null,
    user2_id varchar(64) not null,
    user1_name varchar(255),
    user2_name varchar(255),
    user1_username varchar(64),
    user2_username varchar(64),
    married_at timestamp not null default now(),
    divorced_at timestamp,
    created_by varchar(64)
);

create index if not exists marriage_chat_active_idx on marriage (chat_id, divorced_at);
create index if not exists marriage_user1_idx on marriage (chat_id, user1_id, divorced_at);
create index if not exists marriage_user2_idx on marriage (chat_id, user2_id, divorced_at);
