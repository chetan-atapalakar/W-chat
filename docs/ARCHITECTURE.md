# W Chat Architecture

## First release boundary

W Chat is a native Android application. This foundation includes the Android shell, Supabase email authentication, and the initial database security model. Conversation list, user discovery, message composer, group-management screens, media picker, receipts UI, and notifications are subsequent implementation milestones.

## Android client

- Kotlin and Jetpack Compose provide the native interface.
- A repository layer isolates Supabase SDK calls from composables.
- Supabase Auth owns identity and persisted sessions.
- PostgreSQL is the source of truth for conversations, membership, messages, and receipts.
- Supabase Realtime is a notification channel. Clients must reconcile persisted rows after reconnecting.
- Supabase Storage holds private image and video objects.
- Never ship a Supabase secret/service-role key in the Android app. Only the publishable key belongs in client configuration.

## Message lifecycle target

1. Client generates a UUID idempotency key and adds the outgoing item to a local outbox.
2. Backend validates the authenticated sender and active conversation membership.
3. Message row commits in PostgreSQL.
4. Client marks the item sent only after commit confirmation.
5. Realtime notifies recipient devices; recipients fetch missing rows from PostgreSQL.
6. Recipient records delivery/read receipts for their own user ID.
7. On reconnect, clients fetch after their durable sync cursor and deduplicate by message UUID.

Realtime events are not a durable queue and are not proof of delivery.

## Database

The initial migration creates profiles, direct/group conversations, membership, messages, message receipts, attachment metadata, and user blocks. RLS is enabled on user-facing tables. Direct/group creation uses database functions so membership changes occur in a transaction.

## Media

Use private storage. The first path segment is the conversation UUID. Storage policies verify active membership. The first release object limit is 50 MiB; adjust after testing on target devices and network conditions.
