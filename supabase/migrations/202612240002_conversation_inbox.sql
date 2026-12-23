-- W Chat migration 002: conversation inbox RPC and message activity bookkeeping.
-- Apply after 202612240001_initial_wchat_schema.sql.

create index if not exists profiles_username_search_idx
    on public.profiles (username text_pattern_ops);

create or replace function public.list_my_conversations()
returns table (
    conversation_id uuid,
    conversation_type text,
    title text,
    avatar_path text,
    other_user_id uuid,
    other_username text,
    other_display_name text,
    other_avatar_path text,
    last_message_body text,
    last_message_type text,
    last_message_created_at timestamptz,
    last_message_sender_id uuid
)
language sql
stable
security definer
set search_path = public
as $$
    select
        c.id as conversation_id,
        c.type as conversation_type,
        c.title,
        c.avatar_path,
        peer.id as other_user_id,
        peer.username as other_username,
        case when c.type = 'group' then c.title else peer.display_name end as other_display_name,
        case when c.type = 'group' then c.avatar_path else peer.avatar_path end as other_avatar_path,
        recent.body as last_message_body,
        recent.message_type as last_message_type,
        recent.created_at as last_message_created_at,
        recent.sender_id as last_message_sender_id
    from public.conversation_members mine
    join public.conversations c on c.id = mine.conversation_id
    left join lateral (
        select p.id, p.username, p.display_name, p.avatar_path
        from public.conversation_members member_row
        join public.profiles p on p.id = member_row.user_id
        where member_row.conversation_id = c.id
          and member_row.user_id <> auth.uid()
          and member_row.left_at is null
        order by member_row.joined_at asc
        limit 1
    ) peer on c.type = 'direct'
    left join lateral (
        select m.body, m.message_type, m.created_at, m.sender_id
        from public.messages m
        where m.conversation_id = c.id
          and m.deleted_at is null
        order by m.created_at desc, m.id desc
        limit 1
    ) recent on true
    where mine.user_id = auth.uid()
      and mine.left_at is null
    order by coalesce(recent.created_at, c.updated_at) desc, c.id desc;
$$;

revoke all on function public.list_my_conversations() from public;
grant execute on function public.list_my_conversations() to authenticated;

create or replace function public.touch_conversation_after_message()
returns trigger
language plpgsql
security definer
set search_path = public
as $$
begin
    update public.conversations
       set updated_at = new.created_at
     where id = new.conversation_id;

    insert into public.message_receipts (message_id, user_id)
    select new.id, member_row.user_id
    from public.conversation_members member_row
    where member_row.conversation_id = new.conversation_id
      and member_row.user_id <> new.sender_id
      and member_row.left_at is null
    on conflict (message_id, user_id) do nothing;

    return new;
end;
$$;

drop trigger if exists on_wchat_message_created on public.messages;
create trigger on_wchat_message_created
after insert on public.messages
for each row execute procedure public.touch_conversation_after_message();

revoke all on function public.create_direct_conversation(uuid) from public;
revoke all on function public.create_group(text, uuid[]) from public;
revoke all on function public.leave_conversation(uuid) from public;
revoke all on function public.is_conversation_member(uuid) from public;
grant execute on function public.create_direct_conversation(uuid) to authenticated;
grant execute on function public.create_group(text, uuid[]) to authenticated;
grant execute on function public.leave_conversation(uuid) to authenticated;
grant execute on function public.is_conversation_member(uuid) to authenticated;
