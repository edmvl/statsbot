-- Кастомные команды, добавленные пользователями за 10 звёзд.
create table if not exists custom_command (
    id bigserial primary key,
    chat_id varchar(64) not null,
    command_name varchar(32) not null,
    response_text text not null,
    created_by varchar(64),
    created_at timestamp not null default now(),
    constraint custom_command_chat_name_unique unique (chat_id, command_name)
);

-- Счёт на оплату: пока PENDING, команда ещё не активна.
create table if not exists custom_command_order (
    id bigserial primary key,
    chat_id varchar(64) not null,
    creator_id varchar(64) not null,
    command_name varchar(32) not null,
    response_text text not null,
    amount integer not null,
    status varchar(16) not null default 'PENDING',
    charge_id varchar(128),
    created_at timestamp not null default now(),
    paid_at timestamp
);

create index if not exists custom_command_order_chat_idx on custom_command_order (chat_id, status);
create index if not exists custom_command_order_name_idx on custom_command_order (chat_id, command_name, status);
