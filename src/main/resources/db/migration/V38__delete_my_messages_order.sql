-- Оплата удаления своих сообщений: 10 звёзд, админам бесплатно.
create table if not exists delete_my_messages_order (
    id bigserial primary key,
    chat_id varchar(64) not null,
    user_id varchar(64) not null,
    amount integer not null,
    status varchar(16) not null default 'PENDING',
    charge_id varchar(128),
    created_at timestamp not null default now(),
    paid_at timestamp
);

create index if not exists delete_my_messages_order_user_idx
    on delete_my_messages_order (chat_id, user_id, status);
