# W Chat Production Checklist

Status: [ ] not verified, [x] verified with evidence. Do not check an item because implementation merely exists.

## Android foundation
- [ ] Android Studio sync succeeds on a clean checkout.
- [ ] Debug APK builds in CI.
- [ ] App launches on API 26 and a current Android version.
- [ ] No secrets are committed.
- [ ] App signing and release configuration documented.

## Accounts and profiles
- [ ] Email sign-up and confirmation tested.
- [ ] Sign-in, session restoration, refresh, and sign-out tested.
- [ ] Password reset flow tested.
- [ ] Username discovery and profile editing tested.
- [ ] Avatar upload, replacement, and deletion tested.
- [ ] Account/data deletion implemented and verified.

## Messaging
- [ ] Two independent accounts exchange persisted messages.
- [ ] Realtime updates appear without manual refresh.
- [ ] Pagination and chronological ordering work.
- [ ] Duplicate sends are idempotent.
- [ ] Offline outbox retries safely.
- [ ] Reconnect synchronization fills message gaps.
- [ ] Delivered and read receipts are server-confirmed.
- [ ] Typing and presence expire correctly.

## Groups
- [ ] Group creation is transactional.
- [ ] Admin/member permissions are enforced server-side.
- [ ] Add/remove member operations are tested.
- [ ] Group name/avatar editing works.
- [ ] Leaving a group works and removes access.

## Media
- [ ] Image upload and download tested.
- [ ] Video upload and playback tested.
- [ ] File size and MIME validation enforced.
- [ ] Storage access denied for non-members.
- [ ] Private media access expires as intended.

## Security and operations
- [ ] RLS negative tests pass.
- [ ] Rate limits and abuse reporting are configured.
- [ ] Crash/error monitoring configured.
- [ ] Database backup and restore tested.
- [ ] Dependency and secret scans pass.
- [ ] Privacy policy and terms published.
- [ ] Release rollback procedure tested.
- [ ] Performance and accessibility checks pass.
