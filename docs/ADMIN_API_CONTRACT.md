# ROOTX BD — Remote License & Admin API Contract

This document defines the exact HTTPS API contract already implemented in **ROOTX BD** (`RemoteLicenseClient.kt`), so the future **Backend Server + Admin APK** can be built and connected with **zero code changes** inside ROOTX BD.

## Connection Switch (Zero Rework)
- Client reads `BuildConfig.REMOTE_API_BASE_URL` (from `.env` / Secrets panel via Secrets Gradle Plugin).
- Blank (default) → **Local Mode** (existing SHA-256 lock screen).
- Set to `https://api.yourdomain.com` → **Online Mode** (`1 Key = 1 Device` binding, remote key rotation, instant revoke/ban, maintenance mode, module flags, consent-gated support heartbeat).
- HTTP (`http://`) is rejected by the client. Only `https://` is accepted.

---

## 1. Client Endpoints (Called by ROOTX BD)

### `POST /api/license/activate`
Called when the user enters a key/password on `PasswordLockScreen`.

**Request JSON**
```json
{
  "key": "ROOTX-XXXX-XXXX",
  "deviceHash": "<64-char sha256(packageName:ANDROID_ID)>",
  "shortDeviceId": "ABCD-EF12-3456",
  "deviceModel": "2312DRA50G",
  "manufacturer": "Xiaomi",
  "androidVersion": "15",
  "appVersion": "1.0"
}
```

**Success Response (`200 OK`)**
```json
{
  "ok": true,
  "status": "ACTIVE",
  "message": "License active",
  "token": "<short-lived JWT or opaque bearer token>",
  "expiresAtMillis": 1798761600000,
  "maintenanceMode": false,
  "maintenanceMessage": "",
  "latestVersion": "1.0",
  "disabledFeatures": []
}
```

**Rejection Responses (`401` / `403` / `409` / `503`)**
```json
{
  "ok": false,
  "status": "INVALID_KEY | DEVICE_LIMIT | REVOKED | BANNED | KEY_CHANGED | EXPIRED | MAINTENANCE",
  "message": "Human-readable reason shown on lock screen",
  "maintenanceMode": false,
  "maintenanceMessage": ""
}
```

### `POST /api/license/verify`
Called automatically on `ON_RESUME` (and manually via **Verify License** in Account & Settings).

**Header**: `Authorization: Bearer <token>`

**Request JSON**
```json
{
  "deviceHash": "<64-char sha256>",
  "shortDeviceId": "ABCD-EF12-3456",
  "appVersion": "1.0"
}
```

**Response**: Same JSON schema as `/api/license/activate`.
- On `REVOKED`, `BANNED`, `KEY_CHANGED`, `EXPIRED`, `DEVICE_LIMIT`, or `maintenanceMode: true`, ROOTX BD immediately wipes the Keystore session token and returns to `PasswordLockScreen` displaying `message`.
- On transient network failure (`5xx` / timeout), ROOTX BD does **not** kick out the user.

### `POST /api/device/heartbeat`
Strictly **opt-in**: ROOTX BD sends this ONLY when the user turns ON **Remote Support Consent** in Account & Settings (default is **OFF**).

**Header**: `Authorization: Bearer <token>`

**Request JSON**
```json
{
  "deviceHash": "<64-char sha256>",
  "shortDeviceId": "ABCD-EF12-3456",
  "deviceModel": "2312DRA50G",
  "manufacturer": "Xiaomi",
  "appVersion": "1.0",
  "usbMode": "NONE | ADB | FASTBOOT | EDL_9008 | MTK_USB | USB_OTHER",
  "rootDetected": false,
  "timestampMillis": 1766480000000
}
```

### Supported `disabledFeatures` Keys
Any combination returned in `"disabledFeatures": [...]` disables the corresponding module in ROOTX BD without rebuilding:
- `"unlock"` — Xiaomi BL Unlock
- `"universal_unlock"` — Universal BL Unlock
- `"flash"` — Flash ROM
- `"mi_assistant"` — Mi Assistant
- `"extractor"` — Firmware Extractor
- `"dumper"` — Boot Image Lab / Dumper
- `"chipset"` — Chipset Lab
- `"repair"` — Repair & APK Lab
- `"device_info"` — Device Info
- `"apply"` — Apply Permission / Shell

---

## 2. Admin Endpoints (For Future Admin APK)
All admin endpoints require a separate admin JWT (`Authorization: Bearer <admin_token>`) issued via Argon2/bcrypt login — never embedded in ROOTX BD.

- `POST /api/admin/login` — Admin sign-in (rate-limited, optional TOTP 2FA).
- `POST /api/admin/keys` — Create license key (`maxDevices` = `1` for 1-Key-1-Device, optional expiry, note).
- `GET /api/admin/keys` — List keys and bound device counts.
- `PATCH /api/admin/keys/:id` — Rotate/change key, update `maxDevices`, extend expiry, or disable key (forces `KEY_CHANGED` / `REVOKED` on next `ON_RESUME`).
- `GET /api/admin/devices` — List bound devices (`shortDeviceId`, model, last heartbeat, status, consent state).
- `POST /api/admin/devices/:deviceHash/remove` — Unbind/remove device so key can be used elsewhere or revoke immediately.
- `POST /api/admin/devices/:deviceHash/ban` — Ban or unban device (`BANNED`).
- `GET /api/admin/config` & `PUT /api/admin/config` — Toggle `maintenanceMode`, `maintenanceMessage`, `latestVersion`, and `disabledFeatures`.
- `GET /api/admin/audit-logs` — Immutable admin action history.

---

## 3. Recommended Database Schema (PostgreSQL / SQLite)

```sql
CREATE TABLE admins (
  id TEXT PRIMARY KEY,
  username TEXT UNIQUE NOT NULL,
  password_hash TEXT NOT NULL,
  created_at BIGINT NOT NULL
);

CREATE TABLE license_keys (
  id TEXT PRIMARY KEY,
  key_hash TEXT UNIQUE NOT NULL,
  label TEXT NOT NULL DEFAULT '',
  max_devices INT NOT NULL DEFAULT 1,
  active BOOLEAN NOT NULL DEFAULT TRUE,
  expires_at_millis BIGINT NOT NULL DEFAULT 0,
  key_version INT NOT NULL DEFAULT 1,
  created_at BIGINT NOT NULL
);

CREATE TABLE bound_devices (
  device_hash TEXT PRIMARY KEY,
  short_device_id TEXT NOT NULL,
  license_key_id TEXT REFERENCES license_keys(id) ON DELETE SET NULL,
  device_model TEXT NOT NULL DEFAULT '',
  manufacturer TEXT NOT NULL DEFAULT '',
  android_version TEXT NOT NULL DEFAULT '',
  app_version TEXT NOT NULL DEFAULT '',
  status TEXT NOT NULL DEFAULT 'ACTIVE', -- ACTIVE | REVOKED | BANNED
  last_usb_mode TEXT NOT NULL DEFAULT 'NONE',
  last_root_detected BOOLEAN NOT NULL DEFAULT FALSE,
  last_seen_millis BIGINT NOT NULL DEFAULT 0,
  bound_at_millis BIGINT NOT NULL
);

CREATE TABLE sessions (
  token_hash TEXT PRIMARY KEY,
  device_hash TEXT NOT NULL REFERENCES bound_devices(device_hash) ON DELETE CASCADE,
  license_key_id TEXT NOT NULL REFERENCES license_keys(id) ON DELETE CASCADE,
  key_version INT NOT NULL,
  expires_at_millis BIGINT NOT NULL,
  revoked BOOLEAN NOT NULL DEFAULT FALSE,
  created_at BIGINT NOT NULL
);

CREATE TABLE app_config (
  id INT PRIMARY KEY CHECK (id = 1),
  maintenance_mode BOOLEAN NOT NULL DEFAULT FALSE,
  maintenance_message TEXT NOT NULL DEFAULT '',
  latest_version TEXT NOT NULL DEFAULT '1.0',
  disabled_features_json TEXT NOT NULL DEFAULT '[]',
  updated_at BIGINT NOT NULL
);

CREATE TABLE audit_logs (
  id TEXT PRIMARY KEY,
  admin_id TEXT REFERENCES admins(id),
  action TEXT NOT NULL,
  target TEXT NOT NULL,
  detail TEXT NOT NULL DEFAULT '',
  created_at BIGINT NOT NULL
);
```

## 4. Security Rules
- Hash license keys and bearer tokens with SHA-256 / HMAC before storing in DB.
- Hash admin passwords with Argon2id or bcrypt.
- Enforce strict HTTPS/TLS and per-IP + per-key rate limiting on `/api/license/activate` and `/api/admin/login`.
- Increment `key_version` whenever admin changes/rotates a key so all old sessions fail `/api/license/verify` with `KEY_CHANGED`.
- Never place admin credentials, database keys, or signing secrets inside either APK.
