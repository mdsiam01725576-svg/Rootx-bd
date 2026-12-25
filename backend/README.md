# ROOTX BD Backend Server

Zero-dependency HTTPS-ready backend matching both **ROOTX BD** (`:app`) and **ROOTX Admin** (`:admin`).

## Quick Deploy (Render / Railway / Fly.io / VPS)
1. Deploy `/backend` using `Dockerfile` or run `node server.js` (Node 18+).
2. (Recommended) Set `ADMIN_USERNAME` and a strong `ADMIN_PASSWORD` in your host's environment variables, and mount a persistent volume at `/data` (`DATA_DIR=/data`).
   - If `ADMIN_PASSWORD` is left blank, open **ROOTX Admin APK**, enter your `https://...` URL, tap **Check Server Status**, and claim your first admin password once.
3. Put the deployed HTTPS URL into **ROOTX BD**'s `REMOTE_API_BASE_URL` secret (no code changes required in `:app`).
4. Open **ROOTX Admin APK** (`rootx-admin-debug.apk`), enter the same HTTPS URL, sign in, create `1 Key = 1 Device` license keys, rotate keys, remove/ban devices, toggle Maintenance Mode, and toggle ROOTX BD modules remotely.
