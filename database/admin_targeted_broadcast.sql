-- Targeted (Individual User) Broadcast Support
-- Run this in Supabase SQL Editor.

alter table public.app_broadcasts
add column if not exists target_user_id text;

create index if not exists idx_app_broadcasts_target_user
on public.app_broadcasts(target_user_id)
where is_active = true;
