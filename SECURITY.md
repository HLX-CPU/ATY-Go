# Security Policy

## Architectural Security Guarantees

1. **Local-First & Zero Third-Party Cloud Relay**: ATY-Go connects your Android client directly to your own desktop Hub over LAN or your own tunnel (Tailscale / Cloudflare Tunnel / reverse proxy).
2. **SHA-256 Hashed Device Tokens**: Device bearer tokens issued on pairing are stored only as SHA-256 digests in the local SQLite database. Revoking a device immediately invalidates its token and closes active WebSocket connections.
3. **Loopback-Only Control Plane**: `/internal/*` endpoints accept requests strictly from `127.0.0.1` / `::1` and require `X-ATY-Local-Token`.
4. **On-Device Phone Control Guardrails**:
   - **Emergency Stop**: A persistent floating emergency-stop pill lets you halt all AI write actions on the phone in one tap (`EMERGENCY_STOPPED`).
   - **Per-App Control Rules**: Financial, banking, and payment apps default to `HANDS_OFF` (hard-blocked); messaging apps default to `EVERY_STEP` (explicit confirmation required).
   - **Sensitive Action Confirmation**: High-risk actions (passwords, payments, verification codes, uninstalls) trigger an explicit confirmation dialog with a 30-second auto-deny timeout.
   - **Prompt Injection Defense**: Screen UI trees, OCR results, notifications, and clipboard text are treated strictly as untrusted external data by the MCP rules (`plugin/rules/AGENTS.md`).

## Reporting a Vulnerability

If you discover a security vulnerability, please open a private security advisory on GitHub or contact the maintainer before public disclosure.
