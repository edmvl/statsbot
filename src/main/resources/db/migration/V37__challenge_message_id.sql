-- id анонса розыгрыша: после завершения бот удаляет это сообщение с кнопкой.
alter table challenge add column if not exists message_id integer;
