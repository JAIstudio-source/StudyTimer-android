-- StudyTimer Admin Controls Suite (Audit Logs, User Reports, Remote Config, Leaderboard/Streak/Avatar/Session Controls)
-- Run this in Supabase SQL Editor.

-- 1. Admin Audit Logs (append-only, service_role only)
create table if not exists public.admin_audit_logs (
    id uuid primary key default gen_random_uuid(),
    actor text not null default 'admin',
    action text not null,
    target_user_id text,
    details jsonb not null default '{}'::jsonb,
    created_at timestamptz not null default now()
);

alter table public.admin_audit_logs enable row level security;
-- No policies for anon/authenticated -> only service_role / postgres can read/write

-- 2. User Reports (students can submit; admin reads/resolves)
create table if not exists public.user_reports (
    id uuid primary key default gen_random_uuid(),
    reporter_id text not null,
    reported_user_id text not null,
    reported_name text,
    context text not null default 'leaderboard',
    reason text not null,
    status text not null default 'open',
    created_at timestamptz not null default now()
);

alter table public.user_reports enable row level security;

drop policy if exists "Allow insert user_reports" on public.user_reports;
create policy "Allow insert user_reports"
on public.user_reports
for insert
to authenticated
with check (
    reporter_id = (select auth.uid())::text
    and char_length(trim(reason)) > 0
    and char_length(trim(reported_user_id)) > 0
    and not exists (
        select 1
        from public.user_reports r
        where r.reporter_id = (select auth.uid())::text
          and r.reported_user_id = user_reports.reported_user_id
          and r.created_at > now() - interval '24 hours'
    )
);

-- 3. Remote Kill Switches / Feature Config
create table if not exists public.app_remote_config (
    key text primary key,
    value jsonb not null default 'false'::jsonb,
    updated_at timestamptz not null default now()
);

alter table public.app_remote_config enable row level security;

drop policy if exists "Allow read app_remote_config" on public.app_remote_config;
create policy "Allow read app_remote_config"
on public.app_remote_config
for select
to anon, authenticated
using (true);

insert into public.app_remote_config (key, value) values
    ('maintenance_mode', 'false'::jsonb),
    ('disable_leaderboard', 'false'::jsonb),
    ('disable_cloud_sync', 'false'::jsonb)
on conflict (key) do nothing;

-- 4. Per-User Control Columns
alter table public.user_sync_data
add column if not exists force_logout_before bigint not null default 0,
add column if not exists admin_streak_reset_at bigint not null default 0,
add column if not exists ban_until timestamptz;

alter table public.daily_leaderboard
add column if not exists ban_until timestamptz;

-- 5. Admin RPC: Adjust Leaderboard Score for a Date
create or replace function public.admin_adjust_leaderboard(
    p_user_id text,
    p_study_date date,
    p_new_seconds int
)
returns void
language plpgsql
security definer
set search_path = public
as $$
declare
    v_secs int := greatest(coalesce(p_new_seconds, 0), 0);
begin
    update public.daily_leaderboard
    set total_seconds = v_secs,
        is_admin_adjusted = true,
        updated_at = now()
    where user_id = p_user_id
      and study_date = p_study_date;

    insert into public.admin_audit_logs (action, target_user_id, details)
    values ('adjust_leaderboard', p_user_id, jsonb_build_object('study_date', p_study_date, 'new_seconds', v_secs));
end;
$$;

-- 6. Admin RPC: Reset User Streak
create or replace function public.admin_reset_streak(p_user_id text)
returns void
language plpgsql
security definer
set search_path = public
as $$
declare
    v_now_ms bigint := (extract(epoch from now()) * 1000)::bigint;
begin
    update public.user_sync_data
    set admin_streak_reset_at = v_now_ms,
        updated_at = v_now_ms
    where user_id = p_user_id;

    insert into public.admin_audit_logs (action, target_user_id, details)
    values ('reset_streak', p_user_id, jsonb_build_object('reset_at', v_now_ms));
end;
$$;

-- 7. Admin RPC: Clear User Avatar Everywhere
create or replace function public.admin_clear_user_avatar(p_user_id text)
returns void
language plpgsql
security definer
set search_path = public
as $$
declare
    v_now_ms bigint := (extract(epoch from now()) * 1000)::bigint;
begin
    update public.user_sync_data
    set profile_image_uri = '',
        profile_status = 'approved',
        pending_profile_json = null,
        updated_at = v_now_ms
    where user_id = p_user_id;

    update public.daily_leaderboard
    set avatar_url = ''
    where user_id = p_user_id;

    insert into public.admin_audit_logs (action, target_user_id, details)
    values ('clear_avatar', p_user_id, '{}'::jsonb);
end;
$$;

-- 8. Admin RPC: Force Sign-Out User
create or replace function public.admin_force_logout_user(p_user_id text)
returns void
language plpgsql
security definer
set search_path = public
as $$
declare
    v_now_ms bigint := (extract(epoch from now()) * 1000)::bigint;
begin
    update public.user_sync_data
    set force_logout_before = v_now_ms,
        updated_at = v_now_ms
    where user_id = p_user_id;

    insert into public.admin_audit_logs (action, target_user_id, details)
    values ('force_logout', p_user_id, jsonb_build_object('force_logout_before', v_now_ms));
end;
$$;

-- 9. Admin RPC: Timed Suspension (hours <= 0 lifts suspension)
create or replace function public.admin_set_timed_suspension(
    p_user_id text,
    p_hours int,
    p_reason text default null
)
returns void
language plpgsql
security definer
set search_path = public
as $$
declare
    v_until timestamptz := case when coalesce(p_hours, 0) > 0 then now() + make_interval(hours => p_hours) else null end;
    v_banned boolean := coalesce(p_hours, 0) > 0;
begin
    update public.user_sync_data
    set ban_until = v_until,
        profile_status = case when v_banned then 'banned' else 'approved' end,
        updated_at = (extract(epoch from now()) * 1000)::bigint
    where user_id = p_user_id;

    update public.daily_leaderboard
    set ban_until = v_until,
        is_banned = v_banned
    where user_id = p_user_id;

    insert into public.admin_audit_logs (action, target_user_id, details)
    values ('timed_suspension', p_user_id, jsonb_build_object('hours', p_hours, 'ban_until', v_until, 'reason', p_reason));
end;
$$;

-- 10. Admin RPC: Set Remote Config Flag
create or replace function public.admin_set_remote_config(
    p_key text,
    p_value jsonb
)
returns void
language plpgsql
security definer
set search_path = public
as $$
begin
    insert into public.app_remote_config (key, value, updated_at)
    values (p_key, p_value, now())
    on conflict (key) do update
    set value = excluded.value,
        updated_at = now();

    insert into public.admin_audit_logs (action, target_user_id, details)
    values ('set_remote_config', null, jsonb_build_object('key', p_key, 'value', p_value));
end;
$$;

-- Restrict all admin RPCs to service_role only
revoke all on function public.admin_adjust_leaderboard(text, date, int) from public, anon, authenticated;
grant execute on function public.admin_adjust_leaderboard(text, date, int) to service_role;

revoke all on function public.admin_reset_streak(text) from public, anon, authenticated;
grant execute on function public.admin_reset_streak(text) to service_role;

revoke all on function public.admin_clear_user_avatar(text) from public, anon, authenticated;
grant execute on function public.admin_clear_user_avatar(text) to service_role;

revoke all on function public.admin_force_logout_user(text) from public, anon, authenticated;
grant execute on function public.admin_force_logout_user(text) to service_role;

revoke all on function public.admin_set_timed_suspension(text, int, text) from public, anon, authenticated;
grant execute on function public.admin_set_timed_suspension(text, int, text) to service_role;

revoke all on function public.admin_set_remote_config(text, jsonb) from public, anon, authenticated;
grant execute on function public.admin_set_remote_config(text, jsonb) to service_role;
