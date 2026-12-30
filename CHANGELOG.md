# Changelog

## Unreleased

- Support Minecraft 26.4 and 26.4.1 (protocols 778 and 779) and update the ViaVersion API to 5.13.2.
- Rewrite binary Velocity chat directly in NBT. Paper callbacks keep their structured payloads even when a command button appears in the same message. This prevents the Adventure conversion error on Velocity and Velocity-CTD.
- Support client versions from 1.21.6 on Paper 1.20.5–1.21.5 when ViaVersion runs on the backend. Thanks to [Luca Sacchini](https://github.com/lucke-08) for [PR #1](https://github.com/tommasobenatti/NoConfirmationDialogs/pull/1).
- Convert clickable system chat that plugins write as encoded packets on Velocity. Commands go through Velocity's decoder and command events, with or without compression.
- Count the original click against ViaVersion's byte limit exactly once. Use the same click framing checks on the ViaVersion and Velocity paths.
- Skip decoding encoded chat without command clicks. Validate each JSON component within its size and depth budget, and keep the original message if publishing its token fails.
- Add regression tests for the byte limit, handler cleanup and failed token publication, plus live proxy tests for encoded chat and command cancellation.

## 1.0.2-stable — 2026-11-05

- Pass through Velocity chat whose JSON cannot be parsed. A malformed component does not register a command, and valid messages still convert normally.

## 1.0.1-stable — 2026-10-29

- Fix InteractiveChat/PacketEvents conversion errors (`Unknown tag type: EndBinaryTag`) caused by custom clicks with an absent payload.
- Emit a tiny explicit serializable value; never include or trust command text in the client payload. Token ownership, limits and command routing are unchanged.
- Add a real native-NBT → PacketEvents 2.14.0 → InteractiveChat 2026.1.3.0/addon1.3.1 regression fixture, repeated roundtrips and live-client checks.
- Preserve the original `1.0-stable` release and tag. Upgrade the same JAR on each installed NCD layer; no other plugin or configuration changes are required.

## 1.0-stable — 2026-10-29

First stable release, created and maintained by Tommaso Benatti (`tommasobenatti`).

- One native JAR for Paper/Leaf, Velocity and BungeeCord; automatic chat command conversion with no external plugins or storage.
- Backend-to-proxy token registration covers system, disguised and unsigned decorated player chat while preserving proxy command checks.
- Commands are resolved from per-connection server registries, with no client command echo metadata.
- Fixed pre-release proxy-policy and consumed-request packet-budget gaps. Added strict framing, PLAY guards, native packet-counter accounting, request/data caps and aggregate memory bounds.
- Fixed attach/disable races and close-listener retention; cached native packet layouts and reduced component allocations.
- Added adversarial, lifecycle, resource and actual native-host probes, plus installation coverage comparison, author attribution, download/view badges and MCExp server showcase.

See [audit](docs/AUDIT.md), [verification](docs/VERIFICATION.md) and [server showcase](docs/SERVERS.md).
