-- W Chat migration 006: private per-user FCM device token registry.
-- Apply after 202612240005_message_receipts.sql.
-- Tokens are written only through authenticated RPCs; the Edge Function uses service-role access.

create table if not exists public.device_push_tokens (
    token text primary key,
    user_id uuid not null references auth.users(id) on delete cascade,
    platform text not null default 'android' check (platform in ('android')),
    created_at timestamptz not null default now(),
    updated_at timestamptz not null default now(),
    constraint device_push_token_length check (length(token) between 20 and 4096)
);

create index if not exists device_push_tokens_user_idx
    on public.device_push_tokens (user_id);

alter table public.device_push_tokens enable row level security;
revoke all on table public.device_push_tokens from anon, authenticated;

create or replace function public.register_device_push_token(
    p_token text,
    p_platform text default 'android'
)
returns void
language plpgsql
security definer
set search_path = public
as $$
declare
    current_user_id uuid := auth.uid();
    clean_token text := btrim(coalesce(p_token, ''));
begin
    if current_user_id is null then
        raise exception 'Authentication required';
    end if;
    if length(clean_token) < 20 or length(clean_token) > 4096 then
        raise exception 'Invalid push token';
    end if;
    if coalesce(p_platform, 'android') <> 'android' then
        raise exception 'Unsupported push platform';
    end if;

    insert into public.device_push_tokens (token, user_id, platform, updated_at)
    values (clean_token, current_user_id, 'android', now())
    on conflict (token) do update
       set user_id = excluded.user_id,
           platform = excluded.platform,
           updated_at = now();
end;
$$;

create or replace function public.unregister_device_push_token(p_token text)
returns void
language plpgsql
security definer
set search_path = public
as $$
begin
    if auth.uid() is null then
        raise exception 'Authentication required';
    end if;
    delete from public.device_push_tokens
    where token = btrim(coalesce(p_token, ''))
      and user_id = auth.uid();
end;
$$;

revoke all on function public.register_device_push_token(text, text) from public, anon;
revoke all on function public.unregister_device_push_token(text) from public, anon;
grant execute on function public.register_device_push_token(text, text) to authenticated;
grant execute on function public.unregister_device_push_token(text) to authenticated;

comment on table public.device_push_tokens is
    'Private device registration tokens for W Chat push delivery; never readable by app clients.';
