-- Состояние столов дурака, чтобы партии переживали рестарт приложения.
create table if not exists durak_room (
    room_id varchar(16) primary key,
    state jsonb not null,
    updated_at timestamptz not null default now()
);

create index if not exists durak_room_updated_idx on durak_room (updated_at);
