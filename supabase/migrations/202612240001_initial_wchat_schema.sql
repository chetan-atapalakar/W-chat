-- W Chat initial migration. Apply to a new Supabase project in SQL Editor.
-- The Android client must never use a service-role/secret key.

create table if not exists public.profiles (
    id uuid primary key references auth.users(id) on delete cascade,
    username text not null unique,
    display_name text not null default 'W Chat user',
    avatar_path text,
    about text not null default '',
    created_at timestamptz not null default now(),
    updated_at timestamptz not null default now()
);

create table if not exists public.conversations (
    id uuid primary key default gen_random_uuid(),
    type text not null check (type in ('direct', 'group')),
    title text,
    avatar_path text,
    created_by uuid not null references public.profiles(id),
    created_at timestamptz not null default now(),
    updated_at timestamptz not null default now(),
    constraint group_requires_title check (type <> 'group' or length(trim(coalesce(title, ''))) > 0)
);

create table if not exists public.conversation_members (
    conversation_id uuid not null references public.conversations(id) on delete cascade,
    user_id uuid not null references public.profiles(id) on delete cascade,
    role text not null default 'member' check (role in ('admin', 'member')),
    joined_at timestamptz not null default now(),
    left_at timestamptz,
    last_read_at timestamptz,
    primary key (conversation_id, user_id)
);

create table if not exists public.messages (
    id uuid primary key,
    conversation_id uuid not null references public.conversations(id) on delete cascade,
    sender_id uuid not null references public.profiles(id),
    message_type text not null check (message_type in ('text', 'image', 'video', 'link')),
    body text,
    created_at timestamptz not null default now(),
    edited_at timestamptz,
    deleted_at timestamptz,
    constraint message_has_payload check (
        deleted_at is not null or coalesce(length(trim(body)), 0) > 0
        or message_type in ('image', 'video')
    )
);

create index if not exists messages_conversation_created_idx
    on public.messages (conversation_id, created_at desc, id desc);
create index if not exists conversation_members_user_idx
    on public.conversation_members (user_id, conversation_id)
    where left_at is null;

create table if not exists public.message_receipts (
    message_id uuid not null references public.messages(id) on delete cascade,
    user_id uuid not null references public.profiles(id) on delete cascade,
    delivered_at timestamptz,
    read_at timestamptz,
    primary key (message_id, user_id)
);

create table if not exists public.attachments (
    id uuid primary key default gen_random_uuid(),
    message_id uuid not null references public.messages(id) on delete cascade,
    storage_path text not null unique,
    mime_type text not null,
    size_bytes bigint not null check (size_bytes > 0),
    created_at timestamptz not null default now()
);

create table if not exists public.user_blocks (
    blocker_id uuid not null references public.profiles(id) on delete cascade,
    blocked_id uuid not null references public.profiles(id) on delete cascade,
    created_at timestamptz not null default now(),
    primary key (blocker_id, blocked_id),
    constraint cannot_block_self check (blocker_id <> blocked_id)
);

create or replace function public.handle_new_user()
returns trigger language plpgsql security definer set search_path = public
as $$
declare base_username text;
begin
    base_username := lower(regexp_replace(split_part(coalesce(new.email, 'user'), '@', 1), '[^a-z0-9_]', '', 'g'));
    if base_username = '' then base_username := 'user'; end if;
    insert into public.profiles (id, username, display_name)
    values (
        new.id,
        left(base_username, 18) || '_' || substring(replace(new.id::text, '-', '') from 1 for 6),
        coalesce(nullif(new.raw_user_meta_data ->> 'display_name', ''), 'W Chat user')
    )
    on conflict (id) do nothing;
    return new;
end;
$$;

drop trigger if exists on_auth_user_created_wchat on auth.users;
create trigger on_auth_user_created_wchat
after insert on auth.users for each row execute procedure public.handle_new_user();

-- Security-definer helper avoids recursive evaluation of membership RLS.
create or replace function public.is_conversation_member(target_conversation_id uuid)
returns boolean language sql stable security definer set search_path = public
as $$
    select exists (
        select 1 from public.conversation_members cm
        where cm.conversation_id = target_conversation_id
          and cm.user_id = auth.uid() and cm.left_at is null
    );
$$;

create or replace function public.create_direct_conversation(p_other_user_id uuid)
returns uuid language plpgsql security definer set search_path = public
as $$
declare
    current_user_id uuid := auth.uid();
    new_conversation_id uuid;
begin
    if current_user_id is null then raise exception 'Authentication required'; end if;
    if p_other_user_id is null or p_other_user_id = current_user_id then
        raise exception 'Choose another user';
    end if;
    if not exists (select 1 from public.profiles where id = p_other_user_id) then
        raise exception 'User not found';
    end if;

    select c.id into new_conversation_id
    from public.conversations c
    join public.conversation_members a on a.conversation_id = c.id
        and a.user_id = current_user_id and a.left_at is null
    join public.conversation_members b on b.conversation_id = c.id
        and b.user_id = p_other_user_id and b.left_at is null
    where c.type = 'direct'
      and (select count(*) from public.conversation_members m
           where m.conversation_id = c.id and m.left_at is null) = 2
    limit 1;

    if new_conversation_id is not null then return new_conversation_id; end if;

    insert into public.conversations (type, created_by)
    values ('direct', current_user_id) returning id into new_conversation_id;
    insert into public.conversation_members (conversation_id, user_id, role)
    values
        (new_conversation_id, current_user_id, 'admin'),
        (new_conversation_id, p_other_user_id, 'member');
    return new_conversation_id;
end;
$$;

create or replace function public.create_group(p_title text, p_member_ids uuid[] default '{}')
returns uuid language plpgsql security definer set search_path = public
as $$
declare
    current_user_id uuid := auth.uid();
    new_conversation_id uuid;
begin
    if current_user_id is null then raise exception 'Authentication required'; end if;
    if length(trim(coalesce(p_title, ''))) < 1 or length(trim(p_title)) > 80 then
        raise exception 'Group name must be between 1 and 80 characters';
    end if;

    insert into public.conversations (type, title, created_by)
    values ('group', trim(p_title), current_user_id)
    returning id into new_conversation_id;
    insert into public.conversation_members (conversation_id, user_id, role)
    values (new_conversation_id, current_user_id, 'admin');
    insert into public.conversation_members (conversation_id, user_id, role)
    select new_conversation_id, p.id, 'member'
    from public.profiles p
    where p.id = any(coalesce(p_member_ids, '{}')) and p.id <> current_user_id
    on conflict (conversation_id, user_id) do nothing;
    return new_conversation_id;
end;
$$;

create or replace function public.leave_conversation(p_conversation_id uuid)
returns void language plpgsql security definer set search_path = public
as $$
begin
    if auth.uid() is null then raise exception 'Authentication required'; end if;
    update public.conversation_members set left_at = now()
    where conversation_id = p_conversation_id and user_id = auth.uid() and left_at is null;
    if not found then raise exception 'Active membership not found'; end if;
end;
$$;

alter table public.profiles enable row level security;
alter table public.conversations enable row level security;
alter table public.conversation_members enable row level security;
alter table public.messages enable row level security;
alter table public.message_receipts enable row level security;
alter table public.attachments enable row level security;
alter table public.user_blocks enable row level security;

drop policy if exists "Authenticated users can view profiles" on public.profiles;
create policy "Authenticated users can view profiles"
on public.profiles for select to authenticated using (true);
drop policy if exists "Users can update own profile" on public.profiles;
create policy "Users can update own profile"
on public.profiles for update to authenticated
using (id = auth.uid()) with check (id = auth.uid());

drop policy if exists "Members can view conversations" on public.conversations;
create policy "Members can view conversations"
on public.conversations for select to authenticated using (public.is_conversation_member(id));
drop policy if exists "Members can view membership" on public.conversation_members;
create policy "Members can view membership"
on public.conversation_members for select to authenticated
using (public.is_conversation_member(conversation_id));

drop policy if exists "Members can read messages" on public.messages;
create policy "Members can read messages"
on public.messages for select to authenticated
using (public.is_conversation_member(conversation_id));
drop policy if exists "Members can send messages as themselves" on public.messages;
create policy "Members can send messages as themselves"
on public.messages for insert to authenticated
with check (sender_id = auth.uid() and public.is_conversation_member(conversation_id));
drop policy if exists "Senders can edit their messages" on public.messages;
create policy "Senders can edit their messages"
on public.messages for update to authenticated
using (sender_id = auth.uid() and public.is_conversation_member(conversation_id))
with check (sender_id = auth.uid() and public.is_conversation_member(conversation_id));

drop policy if exists "Recipients can create their own receipts" on public.message_receipts;
create policy "Recipients can create their own receipts"
on public.message_receipts for insert to authenticated
with check (
    user_id = auth.uid()
    and exists (
        select 1 from public.messages m
        where m.id = message_id and m.sender_id <> auth.uid()
          and public.is_conversation_member(m.conversation_id)
    )
);
drop policy if exists "Users can update their own receipts" on public.message_receipts;
create policy "Users can update their own receipts"
on public.message_receipts for update to authenticated
using (user_id = auth.uid()) with check (user_id = auth.uid());

drop policy if exists "Members can view attachment metadata" on public.attachments;
create policy "Members can view attachment metadata"
on public.attachments for select to authenticated
using (
    exists (
        select 1 from public.messages m
        where m.id = message_id and public.is_conversation_member(m.conversation_id)
    )
);

drop policy if exists "Users can view their block list" on public.user_blocks;
create policy "Users can view their block list"
on public.user_blocks for select to authenticated using (blocker_id = auth.uid());
drop policy if exists "Users can create their own blocks" on public.user_blocks;
create policy "Users can create their own blocks"
on public.user_blocks for insert to authenticated with check (blocker_id = auth.uid());
drop policy if exists "Users can remove their own blocks" on public.user_blocks;
create policy "Users can remove their own blocks"
on public.user_blocks for delete to authenticated using (blocker_id = auth.uid());

grant select, update on public.profiles to authenticated;
grant select on public.conversations, public.conversation_members to authenticated;
grant select, insert on public.messages to authenticated;
grant update (body, edited_at, deleted_at) on public.messages to authenticated;
grant select, insert, update on public.message_receipts to authenticated;
grant select on public.attachments to authenticated;
grant select, insert, delete on public.user_blocks to authenticated;
grant execute on function public.is_conversation_member(uuid) to authenticated;
grant execute on function public.create_direct_conversation(uuid) to authenticated;
grant execute on function public.create_group(text, uuid[]) to authenticated;
grant execute on function public.leave_conversation(uuid) to authenticated;

insert into storage.buckets (id, name, public, file_size_limit, allowed_mime_types)
values (
    'chat-media', 'chat-media', false, 52428800,
    array['image/jpeg', 'image/png', 'image/webp', 'image/gif', 'video/mp4', 'video/webm']
)
on conflict (id) do update
set public = false, file_size_limit = excluded.file_size_limit,
    allowed_mime_types = excluded.allowed_mime_types;

drop policy if exists "Conversation members can read media" on storage.objects;
create policy "Conversation members can read media"
on storage.objects for select to authenticated
using (bucket_id = 'chat-media' and public.is_conversation_member(split_part(name, '/', 1)::uuid));
drop policy if exists "Conversation members can upload media" on storage.objects;
create policy "Conversation members can upload media"
on storage.objects for insert to authenticated
with check (bucket_id = 'chat-media' and public.is_conversation_member(split_part(name, '/', 1)::uuid));
drop policy if exists "Owners can delete their uploaded media" on storage.objects;
create policy "Owners can delete their uploaded media"
on storage.objects for delete to authenticated
using (bucket_id = 'chat-media' and owner_id = auth.uid()::text);

do $$
begin
    if not exists (
        select 1 from pg_publication_tables
        where pubname = 'supabase_realtime' and schemaname = 'public' and tablename = 'messages'
    ) then
        alter publication supabase_realtime add table public.messages;
    end if;
end;
$$;
