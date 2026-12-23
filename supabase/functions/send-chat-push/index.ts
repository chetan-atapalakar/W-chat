import { createClient } from "npm:@supabase/supabase-js@2";

type MessageRecord = {
  id: string;
  conversation_id: string;
  sender_id: string;
  message_type: string;
  body: string | null;
  deleted_at: string | null;
};

const encoder = new TextEncoder();

function base64Url(bytes: Uint8Array): string {
  let binary = "";
  for (const byte of bytes) binary += String.fromCharCode(byte);
  return btoa(binary).replace(/=/g, "").replace(/\+/g, "-").replace(/\//g, "_");
}

function encodeJson(value: unknown): string {
  return base64Url(encoder.encode(JSON.stringify(value)));
}

function pemToBytes(value: string): Uint8Array {
  const normalized = value.replace(/\\n/g, "\n");
  const body = normalized
    .replace("-----BEGIN PRIVATE KEY-----", "")
    .replace("-----END PRIVATE KEY-----", "")
    .replace(/\s/g, "");
  return Uint8Array.from(atob(body), (character) => character.charCodeAt(0));
}

async function createGoogleAccessToken(): Promise<string> {
  const clientEmail = Deno.env.get("FCM_CLIENT_EMAIL");
  const privateKey = Deno.env.get("FCM_PRIVATE_KEY");
  if (!clientEmail || !privateKey) {
    throw new Error("FCM service-account secrets are not configured.");
  }

  const now = Math.floor(Date.now() / 1000);
  const header = encodeJson({ alg: "RS256", typ: "JWT" });
  const claims = encodeJson({
    iss: clientEmail,
    scope: "https://www.googleapis.com/auth/firebase.messaging",
    aud: "https://oauth2.googleapis.com/token",
    iat: now,
    exp: now + 3600,
  });
  const unsigned = header + "." + claims;
  const key = await crypto.subtle.importKey(
    "pkcs8",
    pemToBytes(privateKey),
    { name: "RSASSA-PKCS1-v1_5", hash: "SHA-256" },
    false,
    ["sign"],
  );
  const signature = new Uint8Array(
    await crypto.subtle.sign("RSASSA-PKCS1-v1_5", key, encoder.encode(unsigned)),
  );
  const assertion = unsigned + "." + base64Url(signature);

  const response = await fetch("https://oauth2.googleapis.com/token", {
    method: "POST",
    headers: { "Content-Type": "application/x-www-form-urlencoded" },
    body: new URLSearchParams({
      grant_type: "urn:ietf:params:oauth:grant-type:jwt-bearer",
      assertion,
    }),
  });
  const result = await response.json();
  if (!response.ok || typeof result.access_token !== "string") {
    throw new Error("Google OAuth token exchange failed.");
  }
  return result.access_token;
}

function isUnregisteredFcmToken(errorPayload: any): boolean {
  const details = errorPayload?.error?.details;
  return Array.isArray(details) &&
    details.some((detail: any) => detail?.errorCode === "UNREGISTERED");
}

Deno.serve(async (request: Request) => {
  if (request.method !== "POST") {
    return new Response("Method not allowed", { status: 405 });
  }

  const webhookSecret = Deno.env.get("WCHAT_WEBHOOK_SECRET");
  if (!webhookSecret || request.headers.get("x-wchat-webhook-secret") !== webhookSecret) {
    return new Response("Unauthorized", { status: 401 });
  }

  try {
    const payload = await request.json();
    const record = payload?.record as MessageRecord | undefined;
    if (payload?.type !== "INSERT" || !record?.id || !record.conversation_id || !record.sender_id) {
      return Response.json({ error: "Expected an INSERT webhook for public.messages." }, { status: 400 });
    }
    if (record.deleted_at) {
      return Response.json({ sent: 0, skipped: "message deleted" });
    }

    const supabaseUrl = Deno.env.get("SUPABASE_URL");
    const serviceRoleKey = Deno.env.get("SUPABASE_SERVICE_ROLE_KEY");
    const projectId = Deno.env.get("FCM_PROJECT_ID");
    if (!supabaseUrl || !serviceRoleKey || !projectId) {
      throw new Error("Supabase or FCM project secrets are missing.");
    }

    const supabase = createClient(supabaseUrl, serviceRoleKey, {
      auth: { persistSession: false, autoRefreshToken: false },
    });

    const [{ data: members }, { data: sender }, { data: conversation }] = await Promise.all([
      supabase.from("conversation_members")
        .select("user_id")
        .eq("conversation_id", record.conversation_id)
        .is("left_at", null)
        .neq("user_id", record.sender_id),
      supabase.from("profiles")
        .select("display_name")
        .eq("id", record.sender_id)
        .maybeSingle(),
      supabase.from("conversations")
        .select("type,title")
        .eq("id", record.conversation_id)
        .maybeSingle(),
    ]);

    const recipientIds = [...new Set((members ?? []).map((row: { user_id: string }) => row.user_id))];
    if (recipientIds.length === 0) {
      return Response.json({ sent: 0, skipped: "no recipients" });
    }

    const { data: devices, error: devicesError } = await supabase
      .from("device_push_tokens")
      .select("token,user_id")
      .in("user_id", recipientIds);
    if (devicesError) throw devicesError;
    if (!devices || devices.length === 0) {
      return Response.json({ sent: 0, skipped: "no registered devices" });
    }

    const senderName = sender?.display_name?.trim() || "New message";
    const title = conversation?.type === "group" && conversation?.title
      ? senderName + " · " + conversation.title
      : senderName;
    let preview = record.body?.trim() || "";
    if (record.message_type === "image") preview = "Photo";
    if (record.message_type === "video") preview = "Video";
    if (!preview) preview = "New message";
    preview = preview.length > 140 ? preview.slice(0, 137) + "..." : preview;

    const accessToken = await createGoogleAccessToken();
    let sent = 0;
    let invalid = 0;

    await Promise.all((devices as Array<{ token: string; user_id: string }>).map(async (device) => {
      const response = await fetch(
        "https://fcm.googleapis.com/v1/projects/" + encodeURIComponent(projectId) + "/messages:send",
        {
          method: "POST",
          headers: {
            "Authorization": "Bearer " + accessToken,
            "Content-Type": "application/json",
          },
          body: JSON.stringify({
            message: {
              token: device.token,
              data: {
                title,
                body: preview,
                conversation_id: record.conversation_id,
                message_id: record.id,
              },
              android: {
                priority: "HIGH",
                ttl: "86400s",
              },
            },
          }),
        },
      );

      if (response.ok) {
        sent += 1;
        return;
      }

      const errorPayload = await response.json().catch(() => null);
      if (response.status === 404 || isUnregisteredFcmToken(errorPayload)) {
        invalid += 1;
        await supabase.from("device_push_tokens").delete().eq("token", device.token);
      }
      console.error("FCM send failed with HTTP " + response.status);
    }));

    return Response.json({ sent, removed_invalid_tokens: invalid });
  } catch (error) {
    console.error("send-chat-push failed:", error);
    return Response.json({ error: "Unable to deliver message notifications." }, { status: 500 });
  }
});
