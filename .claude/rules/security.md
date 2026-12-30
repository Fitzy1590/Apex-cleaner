---
paths:
  - "app/src/main/**"
---
- New components are `exported="false"` unless Android needs them exported; exported services carry a system permission.
- Never log or store typed or spoken words, passwords, PINs or keys. Diagnostics are off by default and redacted.
- Deletes only through `PathGuard`. Never weaken `PathGuardTest`.
