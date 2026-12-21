# OpenVPN 3 core for Location Spoof: plan (MPL-2.0 option chosen 2026-12-21)

Decision: use the OpenVPN 3 core engine under its MPL-2.0 option (dual licence: AGPL-3.0-only or MPL-2.0; see its LICENSE.md). Do NOT use ics-openvpn app code (GPL-2.0 app, README says it is not a library).

Scope, in order (each step its own PR, reviewed by Luke, not merged by the bot):
1. Licence: add `third_party/openvpn3/LICENSE-MPL-2.0` and notices. No app code yet.
2. Vendor or submodule: openvpn3 core (github.com/schwabe/openvpn3 fork, or OpenVPN's upstream) at a pinned commit. Note its own submodules (mbedTLS, asio, lz4, lzo) need pinning too.
3. Native build: NDK (CI has none yet) with CMake, arm64-v8a and armeabi-v7a, minSdk 26. Compile ovpncli-style JNI glue only; no Java VPN service from ics-openvpn.
4. Glue: hand IP packets in/out of the tunnel to `SpoofEngine`/`OvpnClient`, replacing the hand-written control channel. Keep bypass rules, IPv6 block, banking passthrough and protected-app exclusion exactly as in `net/spoof/SpoofPolicy.kt`.
5. Tests: JVM unit tests for glue parsing; native build must pass in CI. Device test by Luke.

Known limits: cannot compile or run here; no NDK in the sandbox; relay behaviour unverified until a real phone test. Diagnostics export (Copy diagnostics) stays.

## Step 2 status (2026-12-21): pin and dependency check
- Pinned upstream commit: `736792f13868fe0a387c98f531a965e16ff4f173` (OpenVPN/openvpn3, version-string 3.12). Not vendored yet.
- Correction: upstream 3.12 core deps are `asio`, `fmt`, `jsoncpp`, `lz4`, `openssl`, `xxhash` (see its `vcpkg.json`). This plan's earlier mention of mbedTLS and lzo was wrong. Upstream uses OpenSSL, which must be cross-built for Android NDK in CI.
- Entry point for glue: `client/ovpncli.hpp` (`OpenVPNClient`, `Config`, `connect()`, `stop()`, tun-builder callbacks).
- Not yet done: vendoring, NDK/CMake build, JNI glue. Each is a separate CI round. No device test yet.
- Step 2 done (vendored): `third_party/openvpn3/{openvpn,client,LICENSES,LICENSE.md}` copied from commit `736792f`. Not yet built. Upstream `deps/` (vcpkg ports) and `test/` not copied.
- Step 3 next: CMake/NDK build in CI. Needs asio, fmt, jsoncpp, lz4, xxhash, OpenSSL built for Android (arm64-v8a, armeabi-v7a).
