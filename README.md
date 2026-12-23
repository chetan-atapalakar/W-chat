# W Chat

W Chat is a minimal native Android messaging application built with Kotlin and Jetpack Compose.

## Current implementation

- Native Android application shell.
- Supabase email sign-up and sign-in integration.
- Session-aware entry to the authenticated home state.
- Input validation and explicit loading/error/confirmation states.
- PostgreSQL migration for profiles, direct/group conversations, membership, messages, receipts, attachments, and blocks.
- Row Level Security policies and private media bucket policies.
- GitHub Actions Android build workflow.

This is the foundation, not a claim that the complete messenger is finished. Conversation list, user discovery, group-management UI, message send/receive UI, offline outbox, media picker, receipts, and notifications are next milestones.

## Requirements

- Android Studio with Android SDK 36.
- JDK 17.
- Gradle 8.13 (CI installs this version).
- A Supabase project.

## Configure Supabase

1. Create a Supabase project.
2. Copy local.properties.example to local.properties in the repository root.
3. Set SUPABASE_URL to your project URL.
4. Set SUPABASE_PUBLISHABLE_KEY to your publishable key.
5. Never use a Supabase secret/service-role key in the Android application.
6. Open the project in Android Studio and sync Gradle.
7. Apply supabase/migrations/202612240001_initial_wchat_schema.sql in the Supabase SQL editor.

When credentials are missing, the app displays a setup screen instead of attempting a fake sign-in.

## Build

CI installs Gradle 8.13 and runs: gradle --no-daemon assembleDebug

If Gradle is installed locally, run that command from the project root. To generate a Gradle Wrapper for local use, run: gradle wrapper --gradle-version 8.13

## Repository map

- app/: Android application.
- supabase/migrations/: database schema and policies.
- docs/ARCHITECTURE.md: system boundaries and message lifecycle.
- docs/ENGINEERING_STANDARDS.md: mandatory engineering standards.
- PRODUCTION_CHECKLIST.md: release verification gates.

## Security notes

The Android app contains only a Supabase publishable key. Database authorization is enforced through RLS and fixed-search-path security-definer functions. Private chat media is stored in a non-public bucket.

Email confirmation depends on Supabase Auth settings. Configure allowed redirect URLs before enabling deep-link verification.
