-- W Chat migration 005: per-recipient delivered/read receipts with Realtime.
-- Apply after migrations 001–004.

alter table public.message_receipts
    add column if not exists id uuid default gen_random_uuid(),
    add column if not exists conversation_id uuid;

update public.message_receipts r
set conversation_id = m.conversation_id
from public.messages m
where m.id = r.message_id
  and r.conversation_id is null;

update public.message_receipts
set id = gen_random_uuid()
where id is null;

alter table public.message_receipts
    alter column id set default gen_random_uuid(),
    alter column id set not null,
    alter column conversation_id set not null;

alter table public.message_receipts
    drop constraint if exists message_receipts_pkey;

alter table public.message_receipts
    add constraint message_receipts_pkey primary key (id);

alter table public.message_receipts
    add constraint message_receipts_message_user_key unique (message_id, user_id);

do $$
begin
    if not exists (
        select 1
        from pg_constraint
        where conname = 'message_receipts_conversation_id_fkey'
          and conrelid = 'public.message_receipts'::regclass
    ) then
        alter table public.message_receipts
            add constraint message_receipts_conversation_id_fkey
            foreign key (conversation_id)
            references public.conversations(id)
            on delete cascade;
    end if;
end;
$$;

create index if not exists message_receipts_conversation_message_idx
    on public.message_receipts (conversation_id, message_id);

drop policy if exists "Members can view receipt status" on public.message_receipts;
create policy "Members can view receipt status"
on public.message_receipts for select to authenticated
using (public.is_conversation_member(conversation_id));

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

    insert into public.message_receipts (
        conversation_id, message_id, user_id
    )
    select new.conversation_id, new.id, member_row.user_id
    from public.conversation_members member_row
    where member_row.conversation_id = new.conversation_id
      and member_row.user_id <> new.sender_id
      and member_row.left_at is null
    on conflict (message_id, user_id) do nothing;

    return new;
end;
$$;

create or replace function public.mark_conversation_delivered(p_conversation_id uuid)
returns void
language plpgsql
security definer
set search_path = public
as $$
begin
    if auth.uid() is null then
        raise exception 'Authentication required';
    end if;
    if not public.is_conversation_member(p_conversation_id) then
        raise exception 'You are not a member of this conversation';
    end if;

    update public.message_receipts r
       set delivered_at = now()
      from public.messages m
     where m.id = r.message_id
       and r.conversation_id = p_conversation_id
       and r.user_id = auth.uid()
       and m.sender_id <> auth.uid()
       and r.delivered_at is null;
end;
$$;

create or replace function public.mark_conversation_read(p_conversation_id uuid)
returns void
language plpgsql
security definer
set search_path = public
as $$
declare
    current_user_id uuid := auth.uid();
    read_timestamp timestamptz := now();
begin
    if current_user_id is null then
        raise exception 'Authentication required';
    end if;
    if not public.is_conversation_member(p_conversation_id) then
        raise exception 'You are not a member of this conversation';
    end if;

    update public.message_receipts r
       set delivered_at = coalesce(r.delivered_at, read_timestamp),
           read_at = coalesce(r.read_at, read_timestamp)
      from public.messages m
     where m.id = r.message_id
       and r.conversation_id = p_conversation_id
       and r.user_id = current_user_id
       and m.sender_id <> current_user_id
       and r.read_at is null;

    update public.conversation_members
       set last_read_at = read_timestamp
     where conversation_id = p_conversation_id
       and user_id = current_user_id
       and left_at is null;
end;
$$;

revoke all on function public.mark_conversation_delivered(uuid) from public;
revoke all on function public.mark_conversation_read(uuid) from public;
grant execute on function public.mark_conversation_delivered(uuid) to authenticated;
grant execute on function public.mark_conversation_read(uuid) to authenticated;

do $$
begin
    if not exists (
        select 1
        from pg_publication_tables
        where pubname = 'supabase_realtime'
          and schemaname = 'public'
          and tablename = 'message_receipts'
    ) then
        alter publication supabase_realtime add table public.message_receipts;
    end if;
end;
$$;
