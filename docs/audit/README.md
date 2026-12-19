# Venx audit

Venx is a local-first music player: a static PWA (vanilla ES modules, IndexedDB,
service worker) packaged as an Android app with Capacitor, with a thin Java
layer for media playback, widgets and Wi-Fi transfer. There is no backend, no
user account and no server of its own.

- `COMPREHENSIVE_AUDIT_REPORT.md` - scope, method, verdict
- `SECURITY_VULNERABILITY_REPORT.md` - security findings
- `BUGS_AND_DEFECTS.md` - functional defects
- `DATABASE_AUDIT_REPORT.md` - storage audit
- `PERFORMANCE_AUDIT_REPORT.md` - measurements
- `FUNCTIONAL_TEST_REPORT.md` - tests run
- `REMEDIATION_LOG.md` - every change made
- `FINAL_VERIFICATION_REPORT.md` - what was and was not verified

Sections that do not apply (server-side RLS, multi-tenancy, webhooks, CI/CD,
SQL injection, API auth) are marked NOT APPLICABLE rather than invented.
