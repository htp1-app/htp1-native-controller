# shared

Kotlin Multiplatform core — everything except the screens:

- `protocol/` — mso frame parsing (`<verb> <json>`), patch ops, and the RFC 6902 subset the
  device speaks (replace/add/remove, never grows arrays)
- `state/` — `MsoView`, a null-tolerant typed projection over the raw mso tree
- `transport/` — `Transport` seam + `WsTransport` (Ktor, `ws://<host>/ws/controller`)
- `connection/` — `ConnectionEngine` (backoff 1000→×1.1→5000 ms, connected-on-first-`mso`,
  network-regain re-dial, 10 s `getmso` keepalive/status re-poll) + platform `NetworkMonitor`s
- `client/` — `MsoClient` (optimistic writes, debounced batching, echo reconciliation) and
  `Htp1Controller` (every protocol rule: clamps, zeroPoint math, Dirac slot validity, the Dirac
  input-transition guard)
- `Htp1Stack` — composition root both apps construct

Tests run against a scripted device double (`commonTest/testutil/`) — `./gradlew :shared:allTests`
needs no hardware.
