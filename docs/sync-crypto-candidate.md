# SYNC-01C preparation — authenticated envelope candidate (not a deployed protocol)

The isolated, non-publishable [candidate crate](../tests/sync-crypto-probe/Cargo.toml)
is not part of the GraphDesk production Cargo workspace. It does not activate
Sync, create keys for a user, migrate data, implement enrollment or connect to a
server. Its only inputs during CI are fictional byte strings and public,
published test vectors. No secrets or personal files are involved.

## Candidate building blocks and review

- RustCrypto [chacha20poly1305 0.11.0](https://docs.rs/crate/chacha20poly1305/0.11.0)
  with XChaCha20-Poly1305 for authenticated encryption, 256-bit key, random
  24-byte nonce, bounded 64 KiB plaintext and authenticated fixed header.
  This construction is interoperable with established implementations, but the
  [XChaCha IETF draft](https://www.ietf.org/archive/id/draft-irtf-cfrg-xchacha-03.txt)
  is expired, not an RFC. The nonce cannot safely be reused with the same key.
- [ed25519-dalek 3.0.0](https://docs.rs/crate/ed25519-dalek/3.0.0) with the
  strict verifier and typed signing-key API, not raw private/public key
  combination, batch verification, legacy compatibility or hazmat APIs.
  [RUSTSEC-2022-0093](https://rustsec.org/advisories/RUSTSEC-2022-0093.html) was
  fixed in the modern key API. The lock gate explicitly excludes versions
  affected by the recent [curve25519-dalek AVX-512 advisory](https://rustsec.org/advisories/RUSTSEC-2026-0620)
  (patched 4.1.4 within 4.1.x or >=5.1.0); review all resolved dependencies
  against current advisories and licenses before production integration.
- [getrandom 0.4.3](https://docs.rs/getrandom/0.4.3/getrandom/fn.fill.html)
  obtains nonce bytes from the OS CSPRNG; error stops sealing. The probe borrows
  test key material, it does not design key generation, protected storage or
  guarantee memory erasure. Separate [HPKE RFC 9180](https://www.rfc-editor.org/rfc/rfc9180.html)
  device key wrapping, authenticated pairing/epoch chain, recovery and key
  rotation remain design and verification tasks. No custom cryptographic
  primitive or ad hoc key exchange is implemented here.

The first candidate CI [53132770908](https://github.com/azhidev/graphdesk/actions/runs/53132770908)
generated the standalone lock, verified registry checksums and selected patched
curve25519-dalek 5.1.1, then used `cargo test --locked`. The exact lock bytes
are now committed separately with SHA-256 `17f96155f604a286640bcdb1fcb947a87a5821edb5ce211fc5bb04bc4ef92da8`.
Committed-lock [CI 53132974996](https://github.com/azhidev/graphdesk/actions/runs/53132974996) verified that exact SHA-256, 7 tests passed again, and pinned cargo-audit 0.23.0 loaded 1726 RustSec advisories and scanned 35 lock dependencies without a reported dependency vulnerability. Resolved license metadata lists permissive MIT/Apache/BSD options including Unicode-3.0 notice obligations; final license/security review remains a separate gate. No production Cargo.lock or dependency changes. The follow-up exposes a shared opaque-signature verification entry point for the [private relay candidate](sync-relay-candidate.md); re-test and advisory scan passed ([CI 53133410074](https://github.com/azhidev/graphdesk/actions/runs/53133410074)).

## Candidate wire framing

Test-only fixed header, 68 bytes: 4-byte magic, version u16, suite u16, 16-byte
opaque graph, 16-byte opaque device, epoch u64, 16-byte batch ID, ciphertext
length u32, encoded in network/big-endian order for integers. Append 24-byte
nonce, AEAD ciphertext including its 16-byte tag, then 64-byte Ed25519
signature. All exact header bytes are AEAD associated data. A signature
domain-separation prefix followed by the exact header/nonce/ciphertext is the
signed transcript. Header bounds and exact frame length are checked before
allocation/decryption; reject unknown versions, trailing data and malformed
fields. Require the caller's trusted expected graph/device/epoch and verified
public key and verify the signature before AEAD decryption. Neither a header
identifier nor a relay response establishes membership.

Plaintext is opaque bytes to this codec; real event schema validation and
causal checks must follow authenticated decryption. The relay can see
identifiers, ciphertext length, timing and transport cursor; it receives no
content key or plaintext. Sender must persist a single sealed envelope atomically
with the logical event and retry the **exact bytes** for the same batch ID; this
codec alone does not provide durable replay, signed membership, authorization,
nonce/epoch lifetime limits, key lifecycle or authenticated transport.

## Test evidence

Candidate tests: published XChaCha A.3.1 and RFC 8032 Ed25519 known-answer
vectors; Unicode round trip, exact retry-by-copy, randomized nonces; every
single-byte mutation of a small valid envelope rejected; re-signed modified
ciphertext and wrong graph key rejected by AEAD; wrong graph/device/epoch/
signer rejected; strict malformed/truncated/oversized/version/trailing-data
checks and bounded maximum-size roundtrip. All **7 tests passed, 0 failed, 0 ignored** on Ubuntu 24.04 with Rust/Cargo 1.99.1 in the first candidate CI; the lock hash remained unchanged. Committed-lock re-test and advisory scan passed at the exact prior revision; the new opaque verification entry point passed its re-test and advisory scan.

Before approval: pinned lock and dependency license/advisory review, independent
security review, negative enrollment and key restore cases, durable replay
and opaque Relay authorization with actual compatible device builds. Do not
ship or use real content on a test graph based on the codec alone.
