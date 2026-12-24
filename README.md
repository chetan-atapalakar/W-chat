# W Chat

W Chat is a minimal native Android messaging application built with Kotlin and Jetpack Compose.

## Current implementation

- Supabase email sign-up/sign-in with session restoration.
- Database-backed user search, direct conversations, and group creation.
- Editable profiles and profile photo uploads.
- Persistent text messages with Supabase Realtime updates.
- Per-recipient delivered/read receipts for direct and group chats.
- Image/video messages with private Storage uploads, attachment metadata, signed URLs, and in-chat previews.
- Firebase Cloud Messaging Android client, per-user device-token registration, notification channel, and tap-to-open conversation routing.
- Supabase Edge Function using the FCM HTTP v1 API to send message alerts.
- PostgreSQL migrations, Row Level Security, and private media/token storage policies.

Push delivery becomes active only after the Supabase migrations, Edge Function, Database Webhook, Firebase project settings, and server-side secrets are configured.

## Requirements

- Android Studio with Android SDK 36.
- JDK 17.
- Gradle 8.13 (CI installs this version).
- A Supabase project and a Firebase project with Cloud Messaging enabled.

## Configure Supabase

1. Create a Supabase project.
2. Copy `local.properties.example` to `local.properties` in the repository root.
3. Set `SUPABASE_URL` and `SUPABASE_PUBLISHABLE_KEY`.
4. Never put a Supabase secret/service-role key in the Android application.
5. Apply `supabase/migrations/202612240001_initial_wchat_schema.sql`.
6. Apply `supabase/migrations/202612240002_conversation_inbox.sql`.
7. Apply `supabase/migrations/202612240003_profile_avatars.sql`.
8. Apply `supabase/migrations/202612240004_chat_media_messages.sql`.
9. Apply `supabase/migrations/202612240005_message_receipts.sql`.
10. Apply `supabase/migrations/202612240006_device_push_tokens.sql`.
11. Sync Gradle and run the app.

## Configure Firebase Android notifications

1. In Firebase Console, create/select a project and add an Android app with package name `com.wchat.app`.
2. Enable Firebase Cloud Messaging and the Firebase Cloud Messaging API (HTTP v1) in Google Cloud.
3. In Project settings, open the Android app's `google-services.json`.
4. Copy these values from that file into the local, ignored `local.properties`:
   - `FIREBASE_API_KEY`: `client[0].api_key[0].current_key`
   - `FIREBASE_APP_ID`: `client[0].client_info.mobilesdk_app_id`
   - `FIREBASE_PROJECT_ID`: `project_info.project_id`
   - `FIREBASE_SENDER_ID`: `project_info.project_number`
5. Rebuild and install. On the first authenticated launch, Android 13+ asks for notification permission. W Chat registers the FCM token to the signed-in Supabase account. App clients cannot read the token table.

Firebase client values are application configuration, not service-account credentials. Do not commit `local.properties`.

## Deploy the server-side FCM sender

The Firebase service-account private key must stay on the server. Never include it in Android code, app resources, or GitHub.

1. Choose a Google Cloud service account that can send Firebase Cloud Messaging messages for this Firebase project. Obtain its `client_email`, `private_key`, and project ID.
2. Set these Supabase Edge Function secrets in the Dashboard or with the Supabase CLI:
   - `FCM_PROJECT_ID`
   - `FCM_CLIENT_EMAIL`
   - `FCM_PRIVATE_KEY` (complete PEM private key)
   - `SUPABASE_URL`
   - `SUPABASE_SERVICE_ROLE_KEY`
   - `WCHAT_WEBHOOK_SECRET` (long random secret for the database webhook)
3. Deploy `supabase/functions/send-chat-push/index.ts`:
   `supabase functions deploy send-chat-push --no-verify-jwt`
4. In Supabase Dashboard, create a Database Webhook for table `public.messages`, event `INSERT`, targeting the `send-chat-push` Edge Function. Add HTTP header `x-wchat-webhook-secret` with the exact value of `WCHAT_WEBHOOK_SECRET`.
5. Send a message from one account to another signed-in device. A device with notification permission should receive a system notification. Tapping it opens the associated conversation.

The function excludes the sender, targets active conversation members, creates text/photo/video previews, and removes tokens FCM reports as unregistered. The webhook secret and service-account private key belong in Supabase secrets, never in the SQL migration or Android app.

## Build

CI runs `gradle --no-daemon assembleDebug` with Gradle 8.13.

When Supabase configuration is missing, the app displays a setup screen. When Firebase configuration is missing, chat still builds and runs, but push registration is skipped.

## Security

The Android app contains only the Supabase publishable key and Firebase public client configuration. Database access is enforced by RLS and security-definer RPCs. Device tokens are private and writable only through authenticated functions. Chat media remains in a non-public Storage bucket.


## Configure Google sign-in

W Chat includes a native Android Google OAuth button using the Supabase Kotlin Auth SDK and the existing `wchat://auth-callback` deep link.

Before using it:

1. In Google Cloud Console, configure the OAuth consent screen / Google Auth Platform branding and audience.
2. Create an OAuth client ID with application type **Web application**.
3. In the Google OAuth client, add the Supabase callback URL shown on Supabase Dashboard → Authentication → Sign In / Providers → Google as an authorized redirect URI.
4. In Supabase Dashboard → Authentication → Sign In / Providers → Google, enable Google and enter the Web client ID and client secret.
5. In Supabase Dashboard → Authentication → URL Configuration → Redirect URLs, ensure `wchat://auth-callback` is allowed.
6. Save provider settings, install a fresh W Chat build, and test Google sign-in.

The Google OAuth client secret belongs only in Supabase provider settings. Never add it to Android BuildConfig, local.properties, GitHub Actions secrets used by the Android build, or the APK. The app starts the browser-based OAuth flow with `signInWith(Google)`; the existing Android deep-link handler receives the callback.
