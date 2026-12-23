# W Chat Engineering Standards

These requirements are mandatory for release. Code existing in the repository does not mean a requirement is complete; each item needs a passing verification or a recorded exception.

## Product quality
- Native layouts for supported Android sizes.
- Every visible action has a working implementation.
- Explicit loading, empty, success, and error states.
- Accessible labels, touch targets, and screen-reader semantics.
- No fake users, fake messages, or invented presence.

## Security
- Supabase RLS enabled on every user-owned table.
- Authorization checked on every data and storage operation.
- Never ship a service-role key or private server credential in the APK.
- Validate input and media type/size on trusted boundaries.
- Keep private chat media in a private bucket with membership-aware policies.
- Add abuse controls and rate limits before public launch.
- Document account export/deletion and data retention.

## Reliability
- PostgreSQL is the durable source of truth.
- Realtime is a notification mechanism, not the only message transport.
- Idempotent message sends and duplicate reconciliation.
- Retryable outbox and reconnect synchronization.
- Database migration, backup, restore, and rollback procedures.
- Monitor authentication, database, storage, and Realtime failures.

## Quality gates
- Unit tests for input validation and message state transitions.
- Integration tests using at least two real accounts.
- RLS negative tests for non-members and blocked users.
- Reconnect, duplicate-send, offline, and slow-network tests.
- Device testing on a lower-memory Android device.
- Dependency and secret scanning in CI.
