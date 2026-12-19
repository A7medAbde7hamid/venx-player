# Comprehensive audit - Venx

## Scope and method
Read every source file (about 14.5k lines of JS/CSS/HTML and 2.6k lines of
Java), the manifest and resources, the service worker and the build config.
Grepped for remote endpoints, secrets, HTML injection sinks, storage writes and
logging. Ran the existing verification tools where they run.

## What this project is
A static PWA with no server, wrapped in Capacitor. Its risk surface: what it
stores on the device, what it sends to third parties, the Android components it
exposes, the local Wi-Fi transfer server, and the WebView bridge.

## Not applicable
Server-side RLS, multi-tenancy, SQL injection, database users, API
authentication and rate limits, webhooks, CI/CD pipelines, infrastructure
configuration. Named here so the absence is a finding of scope, not an
omission.

## Counts at initial inspection
CRITICAL 0 - HIGH 3 - MEDIUM 3 - LOW 2 - INFO 4

## Verdict
NEEDS IMPROVEMENT. No critical issue, no credential, no exploitable remote
entry point. The three high items are privacy, not compromise: the OS backup
set, undisclosed lookups, plain HTTP on a LAN he may not control. Each has a
small fix; two need Ahmed's decision because they change visible behaviour.
