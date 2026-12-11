-- Admin Subject Moderation & Global Blocked Terms
-- Run this in Supabase SQL Editor.

-- 1. Global blocked terms table (prevents users from using blocked names in display name, motto, or subjects)
create table if not exists public.blocked_terms (
    term text primary key,
    reason text,
    created_at timestamptz not null default now()
);

alter table public.blocked_terms enable row level security;

-- Allow app clients (anon / authenticated) to read blocked_terms
drop policy if exists "Allow read blocked_terms" on public.blocked_terms;
create policy "Allow read blocked_terms"
on public.blocked_terms
for select
to anon, authenticated
using (true);

-- Only service_role / postgres (admin) can insert/update/delete blocked_terms (no write policy for anon/authenticated)

-- 2. Per-user admin subject overrides on user_sync_data
-- Format: { "<old_subject_name_or_id>": "<new_subject_name>" }
alter table public.user_sync_data
add column if not exists admin_subject_overrides jsonb not null default '{}'::jsonb;

-- 3. Helper RPC for Admin Panel to rename a user's subject and optionally block the old name globally
create or replace function public.admin_rename_user_subject(
    p_user_id text,
    p_old_name text,
    p_new_name text,
    p_block_globally boolean default true
)
returns void
language plpgsql
security definer
set search_path = public
as $$
declare
    v_old text := trim(coalesce(p_old_name, ''));
    v_new text := trim(coalesce(p_new_name, 'General'));
begin
    if v_old = '' then
        return;
    end if;

    if v_new = '' then
        v_new := 'General';
    end if;

    -- Record per-user override so the user's app renames the subject & timeline history on next sync
    update public.user_sync_data
    set admin_subject_overrides = coalesce(admin_subject_overrides, '{}'::jsonb) || jsonb_build_object(v_old, v_new),
        updated_at = (extract(epoch from now()) * 1000)::bigint
    where user_id = p_user_id;

    -- Immediately update live leaderboard if they are currently studying that subject
    update public.daily_leaderboard
    set current_subject = v_new
    where user_id = p_user_id
      and lower(trim(current_subject)) = lower(v_old);

    -- Optionally block the old term globally so no user can use it in name, motto, or subjects
    if p_block_globally then
        insert into public.blocked_terms (term, reason)
        values (lower(v_old), 'Blocked by admin')
        on conflict (term) do nothing;
    end if;
end;
$$;

-- Restrict RPC execution to service_role only (admin backend)
revoke all on function public.admin_rename_user_subject(text, text, text, boolean) from public, anon, authenticated;
grant execute on function public.admin_rename_user_subject(text, text, text, boolean) to service_role;
