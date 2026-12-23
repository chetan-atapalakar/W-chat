# W Chat

Native Android messaging application built with Kotlin and Jetpack Compose.

## Project status

This repository contains the initial Android foundation, Supabase authentication integration, database migration, architecture documentation, production checklist, and CI workflow.

## Stack

- Kotlin
- Jetpack Compose
- Supabase Auth, PostgreSQL, Realtime and Storage
- Android Gradle Plugin / Gradle Wrapper

## Setup

1. Open this project in Android Studio.
2. Copy `local.properties.example` to `local.properties`.
3. Add your Supabase project URL and publishable key as documented in `README.md` after importing the source archive.
4. Apply `supabase/migrations/202612240001_initial_wchat_schema.sql` in the Supabase SQL editor.
5. Sync Gradle and run the app.

Never commit production credentials or service-role keys.

## Engineering documentation

- `docs/ARCHITECTURE.md`
- `docs/ENGINEERING_STANDARDS.md`
- `PRODUCTION_CHECKLIST.md`
