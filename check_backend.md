# Backend & Supabase Security Checklist

Issues to fix later using the Supabase plugin.

## 1. Critical — Row Level Security (RLS) & Public Table Exposure
- [ ] **Re-enable and scope RLS on `user_sync_data`, `app_analytics_events`, `app_user_cohorts`, and `app_crash_reports`**
  - **Files:** `database/schema_analytics.sql` (L160–L178), `database/fix_delete_permissions.sql` (L7–L10)
  - **Problem:** `fix_delete_permissions.sql` disables RLS (`DISABLE ROW LEVEL SECURITY`) on all 4 tables, and `schema_analytics.sql` defines `USING (true) WITH CHECK (true)` policies. Anyone with the public `SUPABASE_ANON_KEY` from the APK can read, overwrite, or delete any user's email, preferences, study timeline, crash stack traces, and analytics events (or modify `ban_until` / `force_logout_before`).
  - **Fix:**
    - Re-enable RLS on all 4 tables.
    - For `user_sync_data`: restrict `SELECT` / `INSERT` / `UPDATE` / `DELETE` to `auth.uid()::text = user_id` (and `service_role` for admin).
    - For `app_analytics_events`, `app_user_cohorts`, `app_crash_reports`: allow `INSERT` only (no public `SELECT` or `DELETE` for `anon`/`authenticated`; restrict reads/deletes to `service_role`).

- [ ] **Remove open `FOR ALL` policy on `daily_leaderboard`**
  - **File:** `database/leaderboard_schema.sql` (L40–L44)
  - **Problem:** `Allow anon upsert for leaderboard` uses `FOR ALL USING (true) WITH CHECK (true)`, allowing any `anon` client to directly insert/update/delete any user's leaderboard entry and bypass all anti-cheat RPCs.
  - **Fix:** Drop the `FOR ALL` policy; keep `SELECT` public (excluding banned users) and allow writes only via hardened RPCs or `service_role`.

## 2. Critical — `SECURITY DEFINER` RPCs Missing Caller Identity Check
- [ ] **Enforce `auth.uid()` inside leaderboard & sync RPCs**
  - **Files:** `database/harden_backend_security.sql` (L14–L192, L282+), `database/leaderboard_schema.sql` (L49–L105), `database/study_rooms_schema.sql`
  - **Problem:** `SECURITY DEFINER` RPCs (`record_study_session_leaderboard`, `sync_study_progress_leaderboard`, `update_study_presence`, `sync_offline_study_sessions`, and study room RPCs) accept `p_user_id TEXT` without verifying `auth.uid()::text = p_user_id`. Any caller with the anon key can spoof study sessions or manipulate presence for any `user_id`.
  - **Fix:** Require `auth.uid() IS NOT NULL AND auth.uid()::text = p_user_id` (or derive user ID directly from `auth.uid()::text`) in all user-facing `SECURITY DEFINER` RPCs.

## 3. Critical — Edge Function Authentication & SSRF
- [ ] **Secure `moderate-profile` Edge Function**
  - **File:** `supabase/functions/moderate-profile/index.ts` (L89–L105, L329–L348, L407–L413)
  - **Problem:** `serve` does not verify a webhook secret or caller authorization header, and `fetchImageAsBase64` fetches any `http(s)` URL from `pending_profile_json.avatarUrl`. Anyone can forge moderation triggers, trigger SSRF, or burn Gemini API quota.
  - **Fix:** Require a shared webhook secret header (e.g. `x-webhook-secret`) or `service_role` bearer check, and restrict `avatarUrl` to your Supabase Storage host/bucket URL prefix.

## 4. High — Report Spam & Abuse
- [ ] **Harden `pyq_question_reports` and `user_reports` insert policies**
  - **Files:** `database/pyq_question_reports.sql` (L26–L33), `database/admin_controls_suite.sql` (L32–L36)
  - **Problem:** Both allow `INSERT` for `anon, authenticated` with no `reporter_id = auth.uid()::text` check or rate limiting.
  - **Fix:** Require `authenticated` (or verify `reporter_id = auth.uid()::text` when signed in) and add basic rate-limiting / trigger or RLS guards.

## 5. Note on Client Side When You Fix Backend
- Once RLS is locked down, make sure [CloudSyncApiClient.kt](file:///d:/made%20app/My%20app/Studytimer%20main/StudyTimer-app/app/src/main/java/com/madeby/JAI/CloudSyncApiClient.kt) and [ProfileSyncService.kt](file:///d:/made%20app/My%20app/Studytimer%20main/StudyTimer-app/app/src/main/java/com/madeby/JAI/ProfileSyncService.kt) always refresh and send the user's Supabase JWT instead of falling back to `anonKey` (tracked in the Android fixes).
