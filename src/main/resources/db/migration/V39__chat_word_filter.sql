-- Слова-фильтры теперь принадлежат конкретному чату.
alter table words add column if not exists chat_id varchar(64);

-- Старые общие слова раньше действовали на все чаты. Разносим их по известным
-- группам, чтобы после перехода фильтр не отключился незаметно.
insert into words (chat_id, word)
select distinct l.chat_id, lower(w.word)
from words w
cross join (select distinct chat_id from log where chat_id is not null and chat_id like '-%') l
where w.chat_id is null
  and w.word is not null
  and not exists (
      select 1 from words existing
      where existing.chat_id = l.chat_id
        and lower(existing.word) = lower(w.word)
  );

delete from words where chat_id is null;

create index if not exists words_chat_idx on words (chat_id);
