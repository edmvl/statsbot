-- Очки за партии в дурака: отдельная таблица, чтобы топ не зависел от истории чатов.
create table if not exists durak_score (
    user_id    varchar(64) primary key,
    user_name  varchar(128),
    points     integer not null default 0,
    wins       integer not null default 0,
    games      integer not null default 0,
    updated_at timestamp not null default now()
);

create index if not exists durak_score_points_idx on durak_score (points desc, wins desc);
