-- W Chat migration 004: real image/video messages and attachment metadata.
-- Apply after migrations 001, 002 and 003.
-- Files remain in the existing private chat-media bucket. Access is membership-scoped.

create index if not exists attachments_message_id_idx
    on public.attachments (message_id);

-- Re-scope chat-media uploads to the authenticated sender's own folder.
-- The first path segment is the conversation UUID; the second is the sender UUID.
drop policy if exists "Conversation members can upload media" on storage.objects;
create policy "Conversation members can upload media"
on storage.objects for insert to authenticated
with check (
    bucket_id = 'chat-media'
    and public.is_conversation_member(split_part(name, '/', 1)::uuid)
    and split_part(name, '/', 2) = auth.uid()::text
);

create or replace function public.create_media_message(
    p_message_id uuid,
    p_conversation_id uuid,
    p_message_type text,
    p_body text,
    p_storage_path text,
    p_mime_type text,
    p_size_bytes bigint
)
returns uuid
language plpgsql
security definer
set search_path = public
as $$
declare
    current_user_id uuid := auth.uid();
    expected_path text;
begin
    if current_user_id is null then
        raise exception 'Authentication required';
    end if;
    if not public.is_conversation_member(p_conversation_id) then
        raise exception 'You are not a member of this conversation';
    end if;
    if p_message_id is null then
        raise exception 'Message id is required';
    end if;
    if p_message_type not in ('image', 'video') then
        raise exception 'Only image and video messages are supported';
    end if;
    if p_size_bytes is null or p_size_bytes < 1 or p_size_bytes > 52428800 then
        raise exception 'Media must be between 1 byte and 50 MB';
    end if;

    if p_mime_type not in ('image/jpeg', 'image/png', 'image/webp', 'image/gif',
                           'video/mp4', 'video/webm') then
        raise exception 'Unsupported media type';
    end if;
    if (p_message_type = 'image' and p_mime_type not like 'image/%')
       or (p_message_type = 'video' and p_mime_type not like 'video/%') then
        raise exception 'Media type does not match the message type';
    end if;

    expected_path := p_conversation_id::text || '/' || current_user_id::text || '/' ||
        p_message_id::text || '.' ||
        case p_mime_type
            when 'image/jpeg' then 'jpg'
            when 'image/png' then 'png'
            when 'image/webp' then 'webp'
            when 'image/gif' then 'gif'
            when 'video/mp4' then 'mp4'
            when 'video/webm' then 'webm'
        end;

    if p_storage_path is distinct from expected_path then
        raise exception 'Invalid media storage path';
    end if;

    insert into public.messages (
        id, conversation_id, sender_id, message_type, body
    ) values (
        p_message_id,
        p_conversation_id,
        current_user_id,
        p_message_type,
        nullif(trim(coalesce(p_body, '')), '')
    );

    insert into public.attachments (
        message_id, storage_path, mime_type, size_bytes
    ) values (
        p_message_id, p_storage_path, p_mime_type, p_size_bytes
    );

    return p_message_id;
end;
$$;

create or replace function public.list_conversation_attachments(p_conversation_id uuid)
returns table (
    message_id uuid,
    storage_path text,
    mime_type text,
    size_bytes bigint
)
language sql
stable
security definer
set search_path = public
as $$
    select a.message_id, a.storage_path, a.mime_type, a.size_bytes
    from public.attachments a
    join public.messages m on m.id = a.message_id
    where m.conversation_id = p_conversation_id
      and m.deleted_at is null
      and public.is_conversation_member(p_conversation_id)
    order by a.created_at asc;
$$;

revoke all on function public.create_media_message(uuid, uuid, text, text, text, text, bigint)
    from public;
revoke all on function public.list_conversation_attachments(uuid) from public;
grant execute on function public.create_media_message(uuid, uuid, text, text, text, text, bigint)
    to authenticated;
grant execute on function public.list_conversation_attachments(uuid) to authenticated;
