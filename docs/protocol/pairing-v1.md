# Venx device pairing, protocol v1

Status: the phone side of the handshake and the pairing code exist in 0.2.128.
The paired-device record, the session endpoints and the desktop client do not
exist yet. This document separates what is built from what is designed, so a
desktop author can see both.

Pairing here means one thing: **two instances of Venx on the same network
recognising each other**, so that later work (playback state, transport commands,
the library, audio streaming, sending files) has a session to ride on. File
transfer is one use of a paired session, not the definition of it.

The phone is the authority in this model. It hosts the session, holds the
library and the playback state, and issues what happens; the desktop is a client
that connects, draws, and plays what the phone tells it to. The phone is not a
remote for a desktop player.

## 1. What exists today

- A phone-side listener that runs only while the person has the transfer screen
  open, bound to the phone's Wi-Fi IPv4 address on an ephemeral port.
- An eight-digit code, `SecureRandom`, shown on the phone, sent as `?c=`, compared
  in constant time, twenty wrong guesses ending the session.
- `GET /v1/hello?c=CODE`: a JSON handshake naming the protocol version, the
  device, the app version, the session id and the capabilities this phone can
  serve, with the limits attached.
- `GET /?c=CODE`: the human page.
- `POST /upload?c=CODE&name=FILE`: the file transfer, unchanged.

Everything below section 3 is design, not code. It is written down now so the
handshake does not have to change shape later.

## 2. Discovery and the code

No mDNS, no broadcast, no SSDP. The phone shows `http://<ipv4>:<port>` and an
eight-digit code; the desktop is told the address by the person, or scans the QR
code the phone draws. Pairing starts when the person starts it, on a network they
chose to be on.

The code is a capability for one session, not an identity. It is short-lived by
design: ten minutes, twenty guesses, dead when the screen closes.

## 3. The handshake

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
| `state` | what is playing, position, queue - read from the phone, which owns it | designed |
| `control` | transport commands the phone executes | designed |
| `library` | the phone's library, listed by the phone | designed, needs the bridge below |
| `stream` | audio for a track id, range-capable | designed |
| `pair` | exchange a code for a device token | designed |

Each is a separate flag on purpose. What the desktop side is allowed to do once
paired is a decision for the person, per device, and the phone grants only the
capabilities they chose. Nothing here is granted by default.

## 4. Pairing, and the device record (designed)

The eight-digit code proves someone is in the room with the phone. It is too
weak and too short-lived to be the only thing a desktop app ever shows, so the
first pairing exchanges it for a long-lived device token:

1. Desktop calls `GET /v1/hello?c=CODE` and checks `pair` is offered.
2. Desktop `POST /v1/pair?c=CODE` with its name and a public key (or, before TLS
   exists, a generated device secret).
3. The phone asks the person to confirm the device by name, on the phone. The
   pairing is not completed by the code alone.
4. The phone stores a **paired-device record**: device id, name, the secret or
   public key, the granted capability set, the first and last seen time, and the
   last address it was seen at.
5. Later sessions present the device id and prove possession of the secret; no
   code is read out again. The person can revoke a device from Settings, which
   deletes its record and its capabilities with it.

Stored on the phone, in the app's private storage, never uploaded anywhere. The
record is what makes pairing persist; the code is only what starts it.

## 5. Session endpoints (designed)

All of them sit behind a paired device, not behind the code:

| Method | Path | Capability | Purpose |
| --- | --- | --- | --- |
| `GET` | `/v1/hello` | — | handshake, as above |
| `POST` | `/v1/pair` | `pair` | exchange a code for a device record |
| `GET` | `/v1/state` | `state` | what is playing, position, queue summary |
| `POST` | `/v1/control` | `control` | play, pause, next, previous, seek, volume |
| `GET` | `/v1/library` | `library` | paged track and album listing |
| `GET` | `/v1/stream/{trackId}` | `stream` | the audio bytes, range-capable |
| `POST` | `/upload` | `upload` | the existing transfer, unchanged |

`/v1/stream` must support `Range`, or a desktop player will download whole files
to seek — the same mistake the phone's own Next button made before 0.2.127.

## 6. Security properties, and their limits

What the design provides:

- The listener exists only while the person has the screen open and only for ten
  minutes per session, and only on the Wi-Fi interface.
- The code is compared in constant time with twenty guesses allowed.
- Pairing needs a confirmation on the phone, so a code alone cannot silently
  enrol a device.
- Capabilities are per device and revocable, and default to nothing.
- Uploads cannot escape their folder: names are sanitised and never paths.

What it does not provide yet, and a client author must know:

- **Confidentiality on the network.** Plain HTTP. On a network the person does
  not control, another device can read traffic. The phone warns on open Wi-Fi
  and with a VPN up, and the person can continue anyway.
- **Server authentication.** The desktop cannot prove the phone is the phone; it
  trusts the address it was given.
- **Replay protection.** No per-request nonce or timestamp yet.
- **Any encryption of stored device secrets.** They sit in app-private storage,
  protected by the OS, not by a key derived from anything the person knows.

## 7. What has to come before a desktop app is real

In the order the risk demands:

1. **TLS with a pinned certificate**, self-signed on the phone, pinned by the
   desktop at pairing, so the code is never the only secret and a shared network
   cannot read the session. This is the change that makes pairing usable outside
   a home network, and it should land before any `library` or `stream` endpoint
   carries real data.
2. **The device record and revocation UI**, so pairing persists and the person
   can always see and remove a device.
3. **Per-request authentication** of paired sessions (signature or token plus
   nonce), replacing the code on every later call.
4. **Range-capable streaming**, so seeking does not mean downloading.
5. **Capability negotiation in the handshake**, already started by
   `capabilities`, extended to say which are granted to this device rather than
   which the phone can serve.

None of that is built. What is built is the handshake, the code, and the
transfer, and they are what a client can rely on today.

## 8. One constraint that shapes the library and stream endpoints

The library is not in native storage. It lives in the WebView's IndexedDB: the
track rows, playlists, artwork and lyrics are written by the app's JavaScript,
and the native side only knows a track id and a MediaStore URI. So a native HTTP
server cannot answer `/v1/library` on its own. It needs one of two things:

- the app publishing a snapshot of the library to native storage on every change
  (cheap to serve, but a second copy of the truth), or
- a bridge call from the HTTP handler into the WebView, which only works while
  the app is running - and the session only exists while it is.

**Chosen direction: the bridge.** The HTTP handler asks the running app for the
library, and the app answers from the state it already holds. The consequence is
part of the design, not a limitation to work around: **a paired session exists
only while the app is running.** A desktop client that connects while the app is
closed gets nothing to talk to, and a client that reconnects when the app comes
back gets the current state, because the phone is the source of truth.

The snapshot alternative was rejected: a second copy of the library in native
storage is a second truth that drifts, and the drift would be invisible until a
track was missing from a listing.

## 8a. The gate before any endpoint carries real data

Two things land before `state`, `control`, `library` or `stream` is served to
anything:

1. **TLS with a pinned certificate.** Self-signed on the phone, pinned by the
   desktop on first pairing. Without it, a library listing and an audio stream
   are readable by any device on the same network, and the eight-digit code
   protects only against use, not against reading.
2. **The paired-device record and its revocation.** Pairing persists, the person
   can see every device that has been paired, and can remove one; removing it
   removes its capabilities with it.

Until both exist, the only capabilities served are `hello` and `upload`, both of
which are what the transfer needs.
