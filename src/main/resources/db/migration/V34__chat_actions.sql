-- Настраиваемые действия чата: .погладить → «Иван погладил Петра».
create table if not exists chat_action (
    id bigserial primary key,
    chat_id varchar(64) not null,
    action_name varchar(32) not null,
    past_form varchar(100) not null,
    created_at timestamptz not null default now(),
    constraint chat_action_chat_action_unique unique (chat_id, action_name)
);

create index if not exists chat_action_chat_idx on chat_action (chat_id);
