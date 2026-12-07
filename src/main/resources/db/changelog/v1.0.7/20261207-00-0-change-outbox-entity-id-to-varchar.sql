--liquibase formatted sql
--changeset g1ggl3r:1
--description change outbox.entity_id to varchar: it holds the Kafka message key, which is not always numeric

alter table outbox alter column entity_id type varchar(255) using entity_id::varchar;

comment on column outbox.entity_id is 'Kafka message key (SPACE: spaceId, SPACE_MEMBER: spaceId:userId)';
