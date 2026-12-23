# W Chat

W Chat is a minimal native Android messaging application built with Kotlin and Jetpack Compose.

## Current implementation

- Native Android application shell.
- Supabase email sign-up and sign-in integration.
- Session restoration before selecting the authenticated screen.
- Database-backed user search by username.
- Database-backed direct conversation creation.
- Database-backed group creation with username search and multi-member selection.
- Editable profile display name, username and about text.
- Profile photo upload to a public-read, user-write Supabase Storage bucket.
- Persistent text messages and live message updates through Supabase Realtime.
- Real-time per-recipient message delivery/read receipts for direct and group chats.
- Image and video messages with private Storage uploads, database attachment metadata, signed media URLs and in-chat previews.
- PostgreSQL migrations for profiles, conversations, groups, memberships, messages, receipts, attachments, and user blocks.
- Row Level Security policies and private media bucket policies.
- GitHub Actions Android build workflow.

The current messaging slice supports real one-to-one and group text conversations, plus image/video sharing with captions. Group participant administration, offline outbox, and push notifications remain subsequent milestones.

## Requirements

- Android Studio with Android SDK 36.
- JDK 17.
- Gradle 8.13 (CI installs this version).
- A Supabase project.

## Configure Supabase

1. Create a Supabase project.
2. Copy local.properties.example to local.properties in the repository root.
3. Set SUPABASE_URL and SUPABASE_PUBLISHABLE_KEY.
4. Never use a Supabase secret/service-role key in the Android application.
5. Apply supabase/migrations/202612240001_initial_wchat_schema.sql.
6. Apply supabase/migrations/202612240002_conversation_inbox.sql.
7. Apply supabase/migrations/202612240003_profile_avatars.sql.
8. Apply supabase/migrations/202612240004_chat_media_messages.sql.
9. Apply supabase/migrations/202612240005_message_receipts.sql.
10. Sync Gradle and run the app.

When credentials are missing, the app displays a setup screen instead of attempting a fake sign-in.

## Build

CI installs Gradle 8.13 and runs gradle --no-daemon assembleDebug.

## Security notes

The Android app contains only a Supabase publishable key. Database authorization is enforced through RLS and fixed-search-path security-definer functions. Private chat media is stored in a non-public bucket. Email confirmation depends on your Supabase Auth settings.
