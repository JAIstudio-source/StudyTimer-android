# StudyTimer Admin Controls Reference

Reference for wiring all admin controls into your external Admin Panel (Supabase + Edge Functions + Android app).

---

## 1. Implemented Controls (Ready to Use)

### A. Individual & Global Broadcasts (`app_broadcasts`)
- **Migration:** `database/admin_targeted_broadcast.sql`
- **App handler:** `UpdateChecker.fetchActiveSupabaseBroadcast(userId)`
- **How it works:**
  - `target_user_id IS NULL` → **Global broadcast** (all users).
  - `target_user_id = '<user_id>'` → **Individual user broadcast** (shown only to that user, prioritized over global broadcasts).
- **Columns:** `id`, `title`, `message`, `type` (`info` | `warning` | `update`), `can_dismiss` (bool), `action_url`, `action_text`, `min_version_code`, `max_version_code`, `target_user_id` (`text`, nullable), `is_active` (bool), `created_at`.
- **Example (Send to one user):**
  ```sql
  insert into public.app_broadcasts (title, message, type, can_dismiss, target_user_id, is_active)
  values ('Account Notice', 'Please keep your display name appropriate.', 'warning', true, '<user_id>', true);
  ```

### B. Subject Rename & Global Blocked Terms
- **Migration:** `database/admin_subject_moderation.sql`
- **App handlers:** `SubjectTagManager.applyAdminSubjectOverrides` + `ProfanityFilter.syncBlockedTerms`
- **Admin RPC (`service_role` only):**
  ```sql
  select public.admin_rename_user_subject(
    p_user_id := '<user_id>',
    p_old_name := 'BadSubject',
    p_new_name := 'General',
    p_block_globally := true
  );
  ```
- **What it does:** Renames the user's subject + timeline history, updates `daily_leaderboard.current_subject`, and optionally blocks the old term across **Display Name**, **Motto**, and **Subjects**.

### C. Profile Auto-Moderation & Manual Override
- **Edge Function:** `supabase/functions/moderate-profile/index.ts` (triggered by SQL trigger `on_profile_pending_moderate` on `user_sync_data` when `profile_status = 'pending'`).
- **RPCs (`database/study_rooms_schema.sql`):**
  - `admin_update_profile_status(p_user_id, p_status, p_new_name, p_rejection_reason)`
  - `admin_toggle_user_shadowban(p_user_id, p_is_banned, p_ban_reason)`

### D. Leaderboard Score, Streak Reset & Timed Suspensions
- **Migration:** `database/admin_controls_suite.sql`
- **App handler:** `CloudSyncManager.applyAdminUserControls`
- **RPCs (`service_role` only):**
  - `admin_adjust_leaderboard(p_user_id text, p_study_date date, p_new_seconds int)` — sets `daily_leaderboard.total_seconds` and `is_admin_adjusted = true` for a specific date. *(Important: any Admin Panel action like "Match Device Log" must set `is_admin_adjusted = true`, otherwise the app's anti-cheat reconciler will revert `total_seconds` back to timer-only seconds when opening the Leaderboard.)*
  - `admin_reset_streak(p_user_id text)` — sets `user_sync_data.admin_streak_reset_at`; app resets `current_streak = 0` on next sync.
  - `admin_set_timed_suspension(p_user_id text, p_hours int, p_reason text)` — sets `ban_until` & `is_banned = true` (`p_hours <= 0` lifts suspension).

### E. Force Avatar Wipe & Force Sign-Out
- **Migration:** `database/admin_controls_suite.sql`
- **App handler:** `CloudSyncManager.applyAdminUserControls` + `AuthManager.getLoginTimestamp`
- **RPCs (`service_role` only):**
  - `admin_clear_user_avatar(p_user_id text)` — clears `user_sync_data.profile_image_uri` and `daily_leaderboard.avatar_url`.
  - `admin_force_logout_user(p_user_id text)` — sets `user_sync_data.force_logout_before`; app signs the user out on next sync.

### F. Remote Kill Switches (`app_remote_config`)
- **Migration:** `database/admin_controls_suite.sql`
- **App handler:** `RemoteConfigManager` (10-min cache, synced on `MainActivity.onResume`)
- **Flags:** `maintenance_mode`, `disable_leaderboard`, `disable_cloud_sync` (`true` / `false`).
- **RPC (`service_role` only):**
  ```sql
  select public.admin_set_remote_config('disable_leaderboard', 'true'::jsonb);
  ```

### G. Admin Audit Logs & User Reports
- **Migration:** `database/admin_controls_suite.sql`
- **`admin_audit_logs`:** Append-only log (`service_role` only) automatically populated by all `admin_*` RPCs.
- **`user_reports`:** Students can report users from Leaderboard profile dialogs (`UserReportHelper.submitReport`). Admin reads/updates via `service_role`.

### H. PYQ Question Reports & Individual Chapter Cache Bust (`pyq_question_reports`)
- **Migration:** `database/pyq_question_reports.sql`
- **App handlers:**
  - `PyqQuestionReportHelper.submitReport` (triggered from `Report` button in `PyqPracticeSessionHelper` and `PyqReportDialogHelper`)
  - `PyqBankRepository.fetchIndex` (per-chapter `"v"` / `"version"` cache invalidation)
- **Columns:** `id` (`uuid`), `reporter_id` (`text`), `exam_id` (`text`), `subject_name` (`text`), `chapter_name` (`text`), `question_id` (`text`), `reason` (`text`), `note` (`text`), `status` (`open` | `fixed` | `dismissed`), `created_at` (`timestamptz`).
- **RLS:** `anon`/`authenticated` can `INSERT` only; `service_role` reads and updates `status` from the Admin Panel.
- **Admin Panel workflow (fixing a reported question):**
  1. List open reports (`status = 'open'`) grouped or ordered by `created_at desc`.
  2. Fix that specific `question_id` in `pyq_pipeline/dist/<exam_id>/<subject>/<chapter>.json` (or during re-enrichment) and re-upload **only that chapter JSON** to Supabase Storage (`pyq-bank`).
  3. Increment `"v"` on that chapter's entry inside `<exam_id>/index.json` so the app evicts only that chapter's local cache on next refresh.
  4. Update `pyq_question_reports.status = 'fixed'` (or `'dismissed'`).
- **Example (Admin query & resolve):**
  ```sql
  select id, exam_id, subject_name, chapter_name, question_id, reason, note, created_at
  from public.pyq_question_reports
  where status = 'open'
  order by created_at desc;

  update public.pyq_question_reports
  set status = 'fixed'
  where exam_id = 'jee_main' and question_id = 'P-23-Q23';
  ```

---

## 2. Skipped / Deferred
- **Study Room Moderation (`admin_room_action`):** Skipped for now since Study Rooms are not active.
