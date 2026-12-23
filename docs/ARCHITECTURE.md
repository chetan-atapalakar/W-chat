# W Chat Architecture

## Current release slice

The native Android client uses Kotlin, Jetpack Compose, Supabase Auth, PostgREST, Realtime, and private Storage. The first messaging slice supports username search, transactional direct conversation creation, persistent text-message inserts, history retrieval, and Realtime message updates.

## Message path

1. The signed-in user searches profiles by username.
2. The client calls the create_direct_conversation PostgreSQL function.
3. The function verifies the caller, then creates or returns a direct conversation with membership rows.
4. The client inserts a message with a client-generated UUID.
5. PostgreSQL persists the row and updates conversation activity.
6. Supabase Realtime emits the message table change to the authorized conversation subscriber.
7. The recipient's selectAsFlow subscription emits the updated message list.
8. After a reconnect, the flow fetches database state again.

PostgreSQL is the durable source of truth. Realtime events are not treated as the message store.

## Remaining

- Group creation and administration UI.
- Image/video upload UI and private media access.
- Local Room cache and retryable outbox.
- Read/delivered receipts UI.
- Typing and presence.
- Push notifications.
- Account export/deletion and full production hardening.
