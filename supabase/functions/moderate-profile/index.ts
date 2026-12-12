import { serve } from "https://deno.land/std@0.224.0/http/server.ts";
import { createClient } from "https://esm.sh/@supabase/supabase-js@2.45.0";

type FieldKey = "name" | "bio" | "image";
type Decision = "approve" | "reject" | "unsure";

const GEMINI_API_KEY = Deno.env.get("PROFILE_MODERATION_GEMINI_API_KEY") ?? "";
const TELEGRAM_BOT_TOKEN = Deno.env.get("TELEGRAM_BOT_TOKEN") ?? "";
const TELEGRAM_CHAT_ID = Deno.env.get("TELEGRAM_CHAT_ID") ?? "";
const SUPABASE_URL = Deno.env.get("SUPABASE_URL") ?? "";
const SUPABASE_SERVICE_ROLE_KEY = Deno.env.get("SUPABASE_SERVICE_ROLE_KEY") ?? "";

const GEMINI_MODEL = "gemini-3.5-flash-lite";

// Lightweight warm-instance cache to reduce repeat Gemini calls
const decisionCache = new Map<string, { decision: Decision; expiresAt: number }>();
const CACHE_TTL_MS = 6 * 60 * 60 * 1000;

// Backend per-user daily moderation guard (protects Gemini free tier from modified APKs)
const userDailyModCount = new Map<string, { date: string; count: number }>();
const MAX_DAILY_MOD_CALLS_PER_USER = 6;

function checkAndIncrementUserDailyGuard(userId: string): boolean {
  const today = new Date().toISOString().slice(0, 10);
  const entry = userDailyModCount.get(userId);
  if (!entry || entry.date !== today) {
    userDailyModCount.set(userId, { date: today, count: 1 });
    return true;
  }
  if (entry.count >= MAX_DAILY_MOD_CALLS_PER_USER) {
    return false;
  }
  entry.count += 1;
  return true;
}

const RESERVED_NAMES = [
  "admin",
  "administrator",
  "moderator",
  "mod",
  "official",
  "support",
  "staff",
  "system",
  "studytimer",
  "jaistudio",
];

const URL_OR_SPAM_REGEX =
  /(https?:\/\/|www\.|\.(com|in|org|net|io|me|xyz|co|tk)\b|t\.me\/|wa\.me\/|bit\.ly\/)/i;
const PHONE_REGEX = /(?:\+?\d[\s-]?){10,}/;

function normalizeText(input: string): string {
  return input
    .normalize("NFKC")
    .replace(/[\u200B-\u200D\uFEFF]/g, "")
    .toLowerCase()
    .replace(/0/g, "o")
    .replace(/[1!]/g, "i")
    .replace(/3/g, "e")
    .replace(/[4@]/g, "a")
    .replace(/[5$]/g, "s")
    .replace(/[7+]/g, "t")
    .trim();
}

function deterministicTextCheck(field: "name" | "bio", value: string): Decision | null {
  const trimmed = value.trim();
  if (!trimmed) return "approve";

  if (URL_OR_SPAM_REGEX.test(trimmed) || PHONE_REGEX.test(trimmed)) {
    return "reject";
  }

  const normalized = normalizeText(trimmed);
  if (field === "name") {
    const compact = normalized.replace(/[^a-z0-9]/g, "");
    for (const reserved of RESERVED_NAMES) {
      if (compact === reserved || normalized.split(/\s+/).includes(reserved)) {
        return "reject";
      }
    }
  }
  return null;
}

function getCached(key: string): Decision | null {
  const entry = decisionCache.get(key);
  if (!entry) return null;
  if (Date.now() > entry.expiresAt) {
    decisionCache.delete(key);
    return null;
  }
  return entry.decision;
}

function setCached(key: string, decision: Decision) {
  if (decision === "unsure") return;
  if (decisionCache.size > 500) {
    const firstKey = decisionCache.keys().next().value;
    if (firstKey) decisionCache.delete(firstKey);
  }
  decisionCache.set(key, { decision, expiresAt: Date.now() + CACHE_TTL_MS });
}

async function fetchImageAsBase64(url: string): Promise<{ mimeType: string; data: string } | null> {
  try {
    const resp = await fetch(url);
    if (!resp.ok) return null;
    const contentType = resp.headers.get("content-type") || "image/jpeg";
    const buf = new Uint8Array(await resp.arrayBuffer());
    // Convert bytes to base64 in chunks to avoid call-stack limits
    let binary = "";
    const chunkSize = 0x8000;
    for (let i = 0; i < buf.length; i += chunkSize) {
      binary += String.fromCharCode(...buf.subarray(i, i + chunkSize));
    }
    return { mimeType: contentType.split(";")[0], data: btoa(binary) };
  } catch {
    return null;
  }
}

async function moderateWithGemini(
  fieldsToCheck: Partial<Record<FieldKey, string>>,
): Promise<Partial<Record<FieldKey, Decision>>> {
  const keys = Object.keys(fieldsToCheck) as FieldKey[];
  if (keys.length === 0) return {};

  if (!GEMINI_API_KEY) {
    const fallback: Partial<Record<FieldKey, Decision>> = {};
    for (const k of keys) fallback[k] = "unsure";
    return fallback;
  }

  const parts: Array<Record<string, unknown>> = [];
  const fieldLines: string[] = [];

  if (fieldsToCheck.name !== undefined) {
    fieldLines.push(`- name: "${fieldsToCheck.name}"`);
  }
  if (fieldsToCheck.bio !== undefined) {
    fieldLines.push(`- bio: "${fieldsToCheck.bio}"`);
  }
  if (fieldsToCheck.image !== undefined) {
    const img = await fetchImageAsBase64(fieldsToCheck.image);
    if (!img) {
      // Cannot fetch image cleanly -> escalate only image to human review
      const res: Partial<Record<FieldKey, Decision>> = { image: "unsure" };
      const textOnly: Partial<Record<FieldKey, string>> = {};
      if (fieldsToCheck.name !== undefined) textOnly.name = fieldsToCheck.name;
      if (fieldsToCheck.bio !== undefined) textOnly.bio = fieldsToCheck.bio;
      if (Object.keys(textOnly).length > 0) {
        return { ...res, ...(await moderateWithGemini(textOnly)) };
      }
      return res;
    }
    fieldLines.push(`- image: [attached profile photo]`);
    parts.push({ inline_data: { mime_type: img.mimeType, data: img.data } });
  }

  const prompt = [
    "You moderate profile edits for a student study-timer app.",
    "Evaluate ONLY the submitted fields below. Do not invent or evaluate unsubmitted fields.",
    "Rules:",
    "- ALLOW normal student names, nicknames, anime/cartoon avatars, selfies, study desks, motivational quotes, exam names (JEE, NEET, UPSC, etc.), and benign regional words (e.g., Assam, Class 12).",
    "- REJECT explicit nudity/NSFW, gore, hate symbols/speech, severe profanity or slurs (including English, Hindi, Hinglish, leetspeak), harassment, or spam/promotional links.",
    "- Use 'unsure' ONLY if genuinely ambiguous.",
    `Return strict JSON with keys ONLY from [${keys.map((k) => `"${k}"`).join(", ")}], each mapped to "approve", "reject", or "unsure".`,
    "",
    "Submitted fields:",
    ...fieldLines,
  ].join("\n");

  parts.unshift({ text: prompt });

  try {
    const endpoint = `https://generativelanguage.googleapis.com/v1beta/models/${GEMINI_MODEL}:generateContent?key=${GEMINI_API_KEY}`;
    const resp = await fetch(endpoint, {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify({
        contents: [{ parts }],
        generationConfig: {
          temperature: 0,
          maxOutputTokens: 120,
          responseMimeType: "application/json",
        },
      }),
    });

    if (!resp.ok) {
      console.warn(`Gemini API returned HTTP ${resp.status}`);
      const fallback: Partial<Record<FieldKey, Decision>> = {};
      for (const k of keys) fallback[k] = "unsure";
      return fallback;
    }

    const data = await resp.json();
    const rawText = data?.candidates?.[0]?.content?.parts?.[0]?.text ?? "{}";
    const parsed = JSON.parse(rawText);

    const out: Partial<Record<FieldKey, Decision>> = {};
    for (const k of keys) {
      const val = String(parsed?.[k] ?? "unsure").toLowerCase();
      out[k] = val === "approve" || val === "reject" ? val : "unsure";
    }
    return out;
  } catch (err) {
    console.error("Gemini moderation error:", err);
    const fallback: Partial<Record<FieldKey, Decision>> = {};
    for (const k of keys) fallback[k] = "unsure";
    return fallback;
  }
}

function escapeHtml(str: string): string {
  return str
    .replace(/&/g, "&amp;")
    .replace(/</g, "&lt;")
    .replace(/>/g, "&gt;")
    .replace(/"/g, "&quot;");
}

async function sendTelegramFallback(
  userId: string,
  userEmail: string,
  unsureFields: Partial<Record<FieldKey, { oldVal: string; newVal: string }>>,
) {
  if (!TELEGRAM_BOT_TOKEN || !TELEGRAM_CHAT_ID) return;

  const sections: string[] = ["🛡️ <b>[PROFILE REVIEW NEEDED]</b>\n"];
  if (unsureFields.name) {
    sections.push(
      `👤 <b>Display Name:</b>\n<code>${escapeHtml(unsureFields.name.oldVal)}</code> ➔ <b><code>${escapeHtml(unsureFields.name.newVal)}</code></b>\n`,
    );
  }
  if (unsureFields.bio) {
    sections.push(
      `💬 <b>Bio / Motto:</b>\n<i>"${escapeHtml(unsureFields.bio.oldVal || "None")}"</i> ➔ <b><i>"${escapeHtml(unsureFields.bio.newVal || "None")}"</i></b>\n`,
    );
  }
  if (unsureFields.image) {
    sections.push(`📸 <b>Profile Photo:</b> ⚠️ <code>Needs Manual Check</code>\n`);
  }
  sections.push(
    `──────────────────\n🆔 <b>User ID:</b> <code>${escapeHtml(userId)}</code>` +
      (userEmail ? ` • 📧 <code>${escapeHtml(userEmail)}</code>` : ""),
  );

  const caption = sections.join("\n").slice(0, 1024);
  const replyMarkup = {
    inline_keyboard: [[
      { text: "✅ Approve", callback_data: `approve:${userId}` },
      { text: "❌ Reject", callback_data: `reject:${userId}` },
    ]],
  };

  if (unsureFields.image?.newVal) {
    const resp = await fetch(`https://api.telegram.org/bot${TELEGRAM_BOT_TOKEN}/sendPhoto`, {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify({
        chat_id: TELEGRAM_CHAT_ID,
        photo: unsureFields.image.newVal,
        caption,
        parse_mode: "HTML",
        reply_markup: replyMarkup,
      }),
    });
    if (resp.ok) return;
  }

  await fetch(`https://api.telegram.org/bot${TELEGRAM_BOT_TOKEN}/sendMessage`, {
    method: "POST",
    headers: { "Content-Type": "application/json" },
    body: JSON.stringify({
      chat_id: TELEGRAM_CHAT_ID,
      text: caption,
      parse_mode: "HTML",
      reply_markup: replyMarkup,
    }),
  });
}

async function sendTelegramActionLog(
  userId: string,
  userEmail: string,
  changedFields: FieldKey[],
  decisions: Partial<Record<FieldKey, Decision>>,
  values: { oldName: string; newName: string; oldBio: string; newBio: string; newAvatar: string },
) {
  if (!TELEGRAM_BOT_TOKEN || !TELEGRAM_CHAT_ID || changedFields.length === 0) return;

  const hasApproved = changedFields.some((f) => decisions[f] === "approve");
  const hasRejected = changedFields.some((f) => decisions[f] === "reject");
  const title = hasApproved && hasRejected
    ? "⚖️ <b>[PROFILE AUTO-MODERATED: PARTIAL]</b>"
    : hasRejected
    ? "❌ <b>[PROFILE AUTO-REJECTED]</b>"
    : "✅ <b>[PROFILE AUTO-APPROVED]</b>";

  const lines: string[] = [title, ""];
  for (const f of changedFields) {
    const icon = decisions[f] === "approve" ? "✅" : "❌";
    if (f === "name") {
      lines.push(`${icon} <b>Name:</b> <code>${escapeHtml(values.oldName)}</code> ➔ <code>${escapeHtml(values.newName)}</code>`);
    } else if (f === "bio") {
      lines.push(`${icon} <b>Motto:</b> <i>"${escapeHtml(values.oldBio || "None")}"</i> ➔ <i>"${escapeHtml(values.newBio || "None")}"</i>`);
    } else if (f === "image") {
      lines.push(`${icon} <b>Photo:</b> <code>${decisions[f] === "approve" ? "Approved" : "Rejected (reverted)"}</code>`);
    }
  }
  lines.push(
    `\n──────────────────\n🆔 <b>User ID:</b> <code>${escapeHtml(userId)}</code>` +
      (userEmail ? ` • 📧 <code>${escapeHtml(userEmail)}</code>` : ""),
  );

  const text = lines.join("\n").slice(0, 1024);

  if (changedFields.includes("image") && values.newAvatar.startsWith("http")) {
    const resp = await fetch(`https://api.telegram.org/bot${TELEGRAM_BOT_TOKEN}/sendPhoto`, {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify({
        chat_id: TELEGRAM_CHAT_ID,
        photo: values.newAvatar,
        caption: text,
        parse_mode: "HTML",
      }),
    });
    if (resp.ok) return;
  }

  await fetch(`https://api.telegram.org/bot${TELEGRAM_BOT_TOKEN}/sendMessage`, {
    method: "POST",
    headers: { "Content-Type": "application/json" },
    body: JSON.stringify({
      chat_id: TELEGRAM_CHAT_ID,
      text,
      parse_mode: "HTML",
    }),
  });
}

serve(async (req) => {
  if (req.method !== "POST") {
    return new Response("Method Not Allowed", { status: 405 });
  }

  try {
    const body = await req.json();
    const record = body?.record ?? body;

    if (!record || record.profile_status !== "pending") {
      return new Response(JSON.stringify({ skipped: true, reason: "not pending" }), {
        status: 200,
        headers: { "Content-Type": "application/json" },
      });
    }

    const userId = String(record.user_id ?? "");
    const userEmail = String(record.user_email ?? "");
    if (!userId) {
      return new Response(JSON.stringify({ skipped: true, reason: "missing user_id" }), { status: 200 });
    }

    let pending: Record<string, unknown> = {};
    try {
      pending = typeof record.pending_profile_json === "string"
        ? JSON.parse(record.pending_profile_json)
        : (record.pending_profile_json ?? {});
    } catch {
      pending = {};
    }

    const oldName = String(pending.last_approved_name ?? record.user_name ?? "Student");
    const newName = String(pending.displayName ?? pending.display_name ?? oldName).trim();
    const oldBio = String(pending.last_approved_bio ?? "");
    const newBio = String(pending.bio ?? pending.mood ?? oldBio).trim();
    const oldAvatar = String(pending.last_approved_avatar ?? record.profile_image_uri ?? "");
    const newAvatar = String(pending.avatarUrl ?? pending.avatar_url ?? oldAvatar).trim();

    let changedFields: FieldKey[] = Array.isArray(pending.changed_fields)
      ? (pending.changed_fields as FieldKey[])
      : [];
    if (changedFields.length === 0) {
      if (newName && newName !== oldName) changedFields.push("name");
      if (newBio && newBio !== oldBio) changedFields.push("bio");
      if (pending.photo_changed === true && newAvatar && newAvatar !== oldAvatar) changedFields.push("image");
    }

    const decisions: Partial<Record<FieldKey, Decision>> = {};
    const fieldsForGemini: Partial<Record<FieldKey, string>> = {};

    for (const field of changedFields) {
      if (field === "name") {
        if (newName === oldName) {
          decisions.name = "approve";
        } else {
          const det = deterministicTextCheck("name", newName);
          if (det) {
            decisions.name = det;
          } else {
            const cached = getCached(`name:${normalizeText(newName)}`);
            if (cached) decisions.name = cached;
            else fieldsForGemini.name = newName;
          }
        }
      } else if (field === "bio") {
        if (!newBio || newBio === oldBio) {
          decisions.bio = "approve";
        } else {
          const det = deterministicTextCheck("bio", newBio);
          if (det) {
            decisions.bio = det;
          } else {
            const cached = getCached(`bio:${normalizeText(newBio)}`);
            if (cached) decisions.bio = cached;
            else fieldsForGemini.bio = newBio;
          }
        }
      } else if (field === "image") {
        if (!newAvatar || newAvatar === oldAvatar || !newAvatar.startsWith("http")) {
          decisions.image = "approve";
        } else {
          const cached = getCached(`image:${newAvatar}`);
          if (cached) decisions.image = cached;
          else fieldsForGemini.image = newAvatar;
        }
      }
    }

    if (Object.keys(fieldsForGemini).length > 0) {
      if (!checkAndIncrementUserDailyGuard(userId)) {
        const supabase = createClient(SUPABASE_URL, SUPABASE_SERVICE_ROLE_KEY);
        await supabase
          .from("user_sync_data")
          .update({
            profile_status: "rejected",
            user_name: oldName,
            profile_image_uri: oldAvatar,
            updated_at: Date.now(),
          })
          .eq("user_id", userId);
        return new Response(JSON.stringify({ status: "rate_limited" }), {
          status: 200,
          headers: { "Content-Type": "application/json" },
        });
      }
      const aiResults = await moderateWithGemini(fieldsForGemini);
      for (const [k, d] of Object.entries(aiResults) as Array<[FieldKey, Decision]>) {
        decisions[k] = d;
        if (k === "name") setCached(`name:${normalizeText(newName)}`, d);
        if (k === "bio") setCached(`bio:${normalizeText(newBio)}`, d);
        if (k === "image") setCached(`image:${newAvatar}`, d);
      }
    }

    // If any changed field is unsure -> escalate ONLY unsure fields to Telegram
    const unsureFields: Partial<Record<FieldKey, { oldVal: string; newVal: string }>> = {};
    for (const field of changedFields) {
      if (decisions[field] === "unsure") {
        unsureFields[field] =
          field === "name"
            ? { oldVal: oldName, newVal: newName }
            : field === "bio"
            ? { oldVal: oldBio, newVal: newBio }
            : { oldVal: oldAvatar, newVal: newAvatar };
      }
    }

    if (Object.keys(unsureFields).length > 0) {
      await sendTelegramFallback(userId, userEmail, unsureFields);
      return new Response(JSON.stringify({ status: "escalated_to_telegram", decisions }), {
        status: 200,
        headers: { "Content-Type": "application/json" },
      });
    }

    // All changed fields have a clear approve/reject decision
    const finalName = decisions.name === "reject" ? oldName : newName;
    const finalBio = decisions.bio === "reject" ? oldBio : newBio;
    const finalAvatar = decisions.image === "reject" ? oldAvatar : newAvatar;

    const allRejected =
      changedFields.length > 0 && changedFields.every((f) => decisions[f] === "reject");

    const supabase = createClient(SUPABASE_URL, SUPABASE_SERVICE_ROLE_KEY);
    const updatedPending = {
      ...pending,
      displayName: finalName,
      display_name: finalName,
      bio: finalBio,
      mood: finalBio,
      avatarUrl: finalAvatar,
      avatar_url: finalAvatar,
      moderated_decisions: decisions,
    };

    const { error } = await supabase
      .from("user_sync_data")
      .update({
        profile_status: allRejected ? "rejected" : "approved",
        user_name: finalName,
        profile_image_uri: finalAvatar,
        pending_profile_json: JSON.stringify(updatedPending),
        updated_at: Date.now(),
      })
      .eq("user_id", userId);

    if (error) {
      console.error("Failed to update user_sync_data:", error);
      return new Response(JSON.stringify({ error: error.message }), { status: 500 });
    }

    // Also update daily_leaderboard so approved name/avatar is live immediately
    const { error: lbError } = await supabase
      .from("daily_leaderboard")
      .update({
        user_name: finalName,
        avatar_url: finalAvatar,
      })
      .eq("user_id", userId);

    if (lbError) {
      console.warn("Non-fatal: failed to update daily_leaderboard:", lbError.message);
    }

    // Delete replaced avatar from Supabase Storage so the 1 GB free bucket does not bloat
    if (decisions.image === "approve" && oldAvatar && oldAvatar !== finalAvatar) {
      const marker = "/storage/v1/object/public/avatars/";
      const idx = oldAvatar.indexOf(marker);
      if (idx !== -1) {
        const oldFileName = decodeURIComponent(oldAvatar.slice(idx + marker.length).split("?")[0]);
        if (oldFileName) {
          await supabase.storage.from("avatars").remove([oldFileName]).catch(() => {});
        }
      }
    }

    await sendTelegramActionLog(userId, userEmail, changedFields, decisions, {
      oldName,
      newName,
      oldBio,
      newBio,
      newAvatar,
    });

    return new Response(
      JSON.stringify({ status: allRejected ? "rejected" : "approved", decisions }),
      { status: 200, headers: { "Content-Type": "application/json" } },
    );
  } catch (err) {
    console.error("Unhandled moderate-profile error:", err);
    return new Response(JSON.stringify({ error: String(err) }), { status: 500 });
  }
});
