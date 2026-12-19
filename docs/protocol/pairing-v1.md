# Venx device pairing, protocol v1

Status: the phone side of the handshake and the pairing code exist in 0.2.128.
The sync engine, the paired-device record and the desktop client do not exist.
This document separates what is built from what is designed. The model is
settled - two-way merge, newest wins per field - and nothing is built on top of
it yet.

## 1. What pairing is for

Pairing means one thing: **two instances of Venx on the same network recognising
each other so the same library can be kept in step on both.**

The person already has the same music on the phone and on the computer. What he
adds on the phone should appear on the computer once the two are linked. So this
is not one app serving another, and it is not a remote control: it is **two
copies of one library being kept in sync over a paired session**, with the phone
hosting and initiating.

Two consequences shape everything below:

- Each side holds its own copy. Pairing exchanges *changes*, not a listing. A
  desktop app that asks the phone for the library is the wrong shape.
- Changes carry an identity and a revision, so the same track added on both
  sides, or a change made on both sides while unpaired, resolves instead of
  duplicating.

## 2. What exists today

- A phone-side listener that runs only while the person has the transfer screen
  open, bound to the phone's Wi-Fi IPv4 address on an ephemeral port.
- An eight-digit code, `SecureRandom`, shown on the phone, sent as an
  `X-Venx-Code` header (or `?c=`, still accepted for anything written against
  the older address), compared
  in constant time, twenty wrong guesses ending the session.
- `GET /v1/hello?c=CODE`: a JSON handshake naming the protocol version, the
  device, the app version, the session id, the capabilities this phone can serve
  and the limits.
- `GET /`: the human page. It carries no code and asks for one, so the address is
  safe to read out, scan or keep in a browser's history. It holds no data.
- `POST /upload?name=FILE` with `X-Venx-Code: CODE`: the file transfer. The code
  travels in a header, never in the address.

Everything from section 4 on is design, not code.

## 3. Discovery and the code

No mDNS, no broadcast, no SSDP. The phone shows `http://<ipv4>:<port>` and an
eight-digit code; the computer is told the address by the person, or scans the QR
code the phone draws. Pairing starts when the person starts it, on a network they
chose to be on.

The code is a capability for one session, not an identity. It is short-lived by
design: ten minutes, twenty guesses, dead when the screen closes.

## 4. The handshake

`GET /v1/hello?c=CODE` returns:

```json
{
  "app": "venx",
  "protocol": 1,
  "device": "Pixel 7",
  "android": 34,
  "appVersion": "0.2.128",
  "sessionId": "9f0c…",
  "capabilities": ["hello", "upload"],
  "limits": {
    "maxFileBytes": 33554432,
    "maxSessionBytes": 134217728,
    "maxFiles": 32,
    "sessionWindowMs": 600000,
    "extensions": ["mp3", "m4a", "aac", "flac", "ogg", "wav", "opus"]
  }
}
```

Rules a client can rely on:

- `protocol` is an integer and only increases. Additive fields and new
  capability names do not change it; a breaking change does.
- `capabilities` is the complete list of what this phone will serve in this
  session. A client must not call an endpoint whose capability is absent, and
  must ignore capability names it does not know.
- Limits are read from here, never hard-coded.

### The capability set this design anticipates

| Capability | What it would allow | State |
| --- | --- | --- |
| `hello` | the handshake itself | built |
| `upload` | send a file into the library | built |
| `pair` | exchange a code for a device record | designed |
| `sync` | exchange library changes since a revision | designed |
| `state` | what is playing, position, queue | designed |
| `control` | transport commands the phone executes | designed |

Each is a separate flag on purpose. What a paired computer may do is the
person's decision, per device, and the phone grants only what they chose.

## 5. The sync model (designed, not built)

### 5.1 Identity

A track's identity is its content, not its row id: the same file added on both
sides must land on one entry. The app already computes a fingerprint per track
(`fp`, used by the duplicate finder); that fingerprint is the sync identity, and
the row id stays local.

### 5.2 Revision

Every library record carries a monotonically increasing revision per device:
`(deviceId, revision)`. A change is a record plus the revision that produced it.
A session asks "what changed after revision N" and gets changes, not a library.

### 5.3 Change records

Each change is a small object: the fingerprint, the fields that changed, a
timestamp, the originating device and its revision, and a deletion marker rather
than a silent absence. Deletions have to be explicit or a sync will resurrect
them.

### 5.4 The first sync after pairing

This is the hard case and it must be designed first, not bolted on:

- Both libraries already exist and already differ. The first sync is a full
  comparison by fingerprint, not an incremental one.
- A track present on both sides is not a conflict: it is the same track, and its
  metadata merges field by field with the newer revision winning per field.
- A track present on one side only is added to the other, unless its fingerprint
  appears in the other side's deletion tombstones.
- The result is recorded as a baseline revision on both sides, so the next sync
  is incremental.

### 5.5 Direction: two-way merge (decided)

Changes on the computer flow back to the phone, so this is a **two-way merge**,
not one-way publishing. That decision fixes the shape of the engine:

- **Newest wins, per field.** When the same item changed on both sides, the newer
  change wins field by field. A track whose title was corrected on the computer
  and whose album was corrected on the phone ends with both corrections, not with
  one side's whole row overwriting the other.
- **Tombstones on both sides.** A deletion on either side is recorded and
  exchanged like any other change, so the other side cannot resurrect it.
- **A device id on every change, and echo suppression.** A change that comes back
  to the device that made it is recognised by its device id and its revision and
  is not applied again. Without this, two devices hand the same change back and
  forth forever.

The engine is still not built: the desktop app does not exist, and the gate in
section 6 comes first. What is settled is the model, so it will not be designed
twice.

## 6. The gate before any of it carries real data

Two things land before `sync`, `state` or `control` is served to anything:

1. **TLS with a pinned certificate.** Self-signed on the phone, pinned by the
   computer at pairing. Without it, a library diff is readable by any device on
   the same network, and the code protects only against use, not against reading.
2. **The paired-device record and its revocation.** Pairing persists, the person
   can see every paired device, and removing one removes its capabilities with
   it.

Until both exist, the only capabilities served are `hello` and `upload`.

## 7. Security properties, and their limits

What the design provides:

- The listener exists only while the person has the screen open, only for ten
  minutes per session, and only on the Wi-Fi interface.
- The code is compared in constant time, with twenty guesses allowed.
- Pairing needs a confirmation on the phone, so a code alone cannot silently
  enrol a computer.
- Capabilities are per device, revocable, and default to nothing.
- Uploads cannot escape their folder: names are sanitised and never paths.

What it does not provide yet:

- **Confidentiality on the network.** Plain HTTP. On a network the person does
  not control, another device can read the diff. The phone warns on open Wi-Fi
  and with a VPN up.
- **Server authentication.** The computer cannot prove the phone is the phone.
- **Replay protection.** No per-request nonce or timestamp yet.
- **Encryption of stored device secrets.** They sit in app-private storage,
  protected by the OS.

## 8. Order of work

1. ~~One-way or two-way.~~ Decided: two-way merge, newest wins per field.
2. TLS with a pinned certificate, and the device record with revocation.
3. The first-sync comparison and the revision baseline.
4. Incremental change exchange.
5. Only then: state and control, if a desktop player still wants them.

## 9. One constraint worth stating once

The library lives in the WebView's IndexedDB, not in native storage. Whatever
serves sync has to reach it while the app is running, which means the session
exists only while the app does. A computer that connects with the app closed
gets nothing to talk to; a computer that reconnects when the app comes back gets
the changes since its last revision. The snapshot alternative - a second copy of
the library in native storage - was rejected: two copies of the truth drift, and
the drift stays invisible until something is missing.
