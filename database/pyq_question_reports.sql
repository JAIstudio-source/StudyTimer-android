-- PYQ Question Reports table (students submit broken/wrong questions; admins review/resolve)
-- Run this in Supabase SQL Editor.

create table if not exists public.pyq_question_reports (
    id uuid primary key default gen_random_uuid(),
    reporter_id text not null default 'guest',
    exam_id text not null,
    subject_name text not null default '',
    chapter_name text not null default '',
    question_id text not null,
    reason text not null,
    note text not null default '',
    status text not null default 'open',
    created_at timestamptz not null default now()
);

create index if not exists idx_pyq_question_reports_status_created
    on public.pyq_question_reports (status, created_at desc);

create index if not exists idx_pyq_question_reports_qid
    on public.pyq_question_reports (exam_id, question_id);

alter table public.pyq_question_reports enable row level security;

drop policy if exists "Allow insert pyq_question_reports" on public.pyq_question_reports;
create policy "Allow insert pyq_question_reports"
on public.pyq_question_reports
for insert
to anon, authenticated
with check (
    char_length(trim(question_id)) > 0
    and char_length(trim(reason)) > 0
);
