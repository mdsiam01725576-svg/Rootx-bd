'use strict';

/**
 * ROOTX BD — Remote License & Admin Control Server
 * Matches /docs/ADMIN_API_CONTRACT.md, ROOTX BD RemoteLicenseClient.kt, and :admin AdminApiClient.kt.
 * Uses only Node.js built-in modules (http, crypto, fs, path) — zero external dependencies.
 */

const http = require('node:http');
const crypto = require('node:crypto');
const fs = require('node:fs');
const path = require('node:path');

const PORT = Number(process.env.PORT || 8080);
const HOST = process.env.HOST || '0.0.0.0';
const BASE_DATA_DIR = path.resolve(process.env.DATA_DIR || path.join(__dirname, 'data'));
const DATA_FILE = path.resolve(BASE_DATA_DIR, 'store.json');
if (!DATA_FILE.startsWith(BASE_DATA_DIR + path.sep)) {
  throw new Error('DATA_FILE must stay inside DATA_DIR');
}

const ENV_ADMIN_USERNAME = (process.env.ADMIN_USERNAME || 'admin').trim();
const ENV_ADMIN_PASSWORD = process.env.ADMIN_PASSWORD || '';
const ALLOWED_ORIGIN = (process.env.ALLOWED_ORIGIN || '').trim();
const CLIENT_SESSION_TTL_MS = Number(process.env.CLIENT_SESSION_TTL_MS || 7 * 24 * 60 * 60 * 1000);
const ADMIN_SESSION_TTL_MS = Number(process.env.ADMIN_SESSION_TTL_MS || 24 * 60 * 60 * 1000);
const MAX_BODY_BYTES = 64 * 1024;
const MAX_AUDIT_LOGS = 500;

const VALID_FEATURE_KEYS = new Set([
  'unlock',
  'universal_unlock',
  'flash',
  'mi_assistant',
  'extractor',
  'dumper',
  'chipset',
  'repair',
  'device_info',
  'apply'
]);

// --- Crypto Helpers ---
function sha256Hex(input) {
  return crypto.createHash('sha256').update(String(input)).digest('hex');
}

function hashPassword(password) {
  const salt = crypto.randomBytes(16).toString('hex');
  const derived = crypto.scryptSync(String(password), salt, 64).toString('hex');
  return `${salt}:${derived}`;
}

function verifyPasswordHash(password, stored) {
  if (!stored || typeof stored !== 'string' || !stored.includes(':')) return false;
  const [salt, expectedHex] = stored.split(':');
  if (!salt || !expectedHex) return false;
  const actualBuf = crypto.scryptSync(String(password), salt, 64);
  const expectedBuf = Buffer.from(expectedHex, 'hex');
  if (actualBuf.length !== expectedBuf.length) return false;
  return crypto.timingSafeEqual(actualBuf, expectedBuf);
}

function constantTimeStringMatch(a, b) {
  const bufA = Buffer.from(sha256Hex(a), 'hex');
  const bufB = Buffer.from(sha256Hex(b), 'hex');
  return crypto.timingSafeEqual(bufA, bufB);
}

function makeOpaqueToken(prefix) {
  return `${prefix}_${crypto.randomBytes(32).toString('base64url')}`;
}

function maskKeyHint(rawKey) {
  const clean = String(rawKey || '').trim();
  if (clean.length <= 4) return '••••';
  return `${clean.slice(0, 4)}••••${clean.slice(-3)}`;
}

// --- Persistent Store ---
function defaultStore() {
  return {
    admin: null, // { id, username, passwordHash, createdAtMillis }
    licenseKeys: [], // { id, keyHash, keyHint, label, maxDevices, active, expiresAtMillis, keyVersion, createdAtMillis }
    devices: [], // { deviceHash, shortDeviceId, licenseKeyId, deviceModel, manufacturer, androidVersion, appVersion, status, lastUsbMode, lastRootDetected, lastSeenMillis, boundAtMillis }
    clientSessions: [], // { tokenHash, deviceHash, licenseKeyId, keyVersion, expiresAtMillis, revoked, createdAtMillis }
    adminSessions: [], // { tokenHash, adminId, username, expiresAtMillis, revoked, createdAtMillis }
    config: {
      maintenanceMode: false,
      maintenanceMessage: '',
      latestVersion: '1.0',
      disabledFeatures: [],
      updatedAtMillis: Date.now()
    },
    auditLogs: [] // { id, adminUsername, action, target, detail, createdAtMillis }
  };
}

function loadStore() {
  fs.mkdirSync(BASE_DATA_DIR, { recursive: true });
  if (!fs.existsSync(DATA_FILE)) return defaultStore();
  try {
    const raw = fs.readFileSync(DATA_FILE, 'utf8');
    const parsed = JSON.parse(raw);
    return { ...defaultStore(), ...parsed, config: { ...defaultStore().config, ...(parsed.config || {}) } };
  } catch {
    return defaultStore();
  }
}

let store = loadStore();

function saveStore() {
  fs.mkdirSync(BASE_DATA_DIR, { recursive: true });
  const tmpFile = `${DATA_FILE}.${process.pid}.tmp`;
  fs.writeFileSync(tmpFile, JSON.stringify(store, null, 2), { encoding: 'utf8', mode: 0o600 });
  fs.renameSync(tmpFile, DATA_FILE);
}

function addAudit(adminUsername, action, target, detail) {
  store.auditLogs.unshift({
    id: crypto.randomUUID(),
    adminUsername: String(adminUsername || 'admin').slice(0, 64),
    action: String(action).slice(0, 48),
    target: String(target || '').slice(0, 128),
    detail: String(detail || '').slice(0, 240),
    createdAtMillis: Date.now()
  });
  if (store.auditLogs.length > MAX_AUDIT_LOGS) {
    store.auditLogs.length = MAX_AUDIT_LOGS;
  }
}

// --- Rate Limiting (Sliding Window per IP) ---
const rateBuckets = new Map();
function isRateLimited(bucketKey, maxRequests, windowMs) {
  const now = Date.now();
  const prev = (rateBuckets.get(bucketKey) || []).filter((ts) => now - ts < windowMs);
  if (prev.length >= maxRequests) {
    rateBuckets.set(bucketKey, prev);
    return true;
  }
  prev.push(now);
  rateBuckets.set(bucketKey, prev);
  if (rateBuckets.size > 5000) {
    for (const [k, arr] of rateBuckets.entries()) {
      if (arr.every((ts) => now - ts >= windowMs)) rateBuckets.delete(k);
    }
  }
  return false;
}

function getClientIp(req) {
  const fwd = String(req.headers['x-forwarded-for'] || '').split(',')[0].trim();
  return fwd || req.socket?.remoteAddress || 'unknown';
}

// --- HTTP Helpers ---
function sendJson(req, res, statusCode, payload) {
  const body = JSON.stringify(payload);
  const headers = {
    'Content-Type': 'application/json; charset=utf-8',
    'Content-Length': Buffer.byteLength(body),
    'X-Content-Type-Options': 'nosniff',
    'Cache-Control': 'no-store',
    'Referrer-Policy': 'no-referrer'
  };
  const origin = req.headers.origin;
  if (ALLOWED_ORIGIN && origin === ALLOWED_ORIGIN) {
    headers['Access-Control-Allow-Origin'] = ALLOWED_ORIGIN;
    headers['Vary'] = 'Origin';
  }
  res.writeHead(statusCode, headers);
  res.end(body);
}

function readJsonBody(req) {
  return new Promise((resolve, reject) => {
    const chunks = [];
    let total = 0;
    req.on('data', (chunk) => {
      total += chunk.length;
      if (total > MAX_BODY_BYTES) {
        reject(new Error('PAYLOAD_TOO_LARGE'));
        req.destroy();
        return;
      }
      chunks.push(chunk);
    });
    req.on('end', () => {
      if (chunks.length === 0) return resolve({});
      try {
        const parsed = JSON.parse(Buffer.concat(chunks).toString('utf8'));
        if (!parsed || typeof parsed !== 'object' || Array.isArray(parsed)) {
          return reject(new Error('INVALID_JSON'));
        }
        resolve(parsed);
      } catch {
        reject(new Error('INVALID_JSON'));
      }
    });
    req.on('error', () => reject(new Error('READ_ERROR')));
  });
}

function extractBearer(req) {
  const header = String(req.headers.authorization || '');
  if (!header.startsWith('Bearer ')) return '';
  return header.slice(7).trim();
}

function configSnapshot() {
  return {
    maintenanceMode: Boolean(store.config.maintenanceMode),
    maintenanceMessage: String(store.config.maintenanceMessage || ''),
    latestVersion: String(store.config.latestVersion || '1.0'),
    disabledFeatures: Array.isArray(store.config.disabledFeatures) ? store.config.disabledFeatures : []
  };
}

function requireAdmin(req, res) {
  const token = extractBearer(req);
  if (!token) {
    sendJson(req, res, 401, { ok: false, message: 'Admin authentication required.' });
    return null;
  }
  const tokenHash = sha256Hex(token);
  const sess = store.adminSessions.find((s) => s.tokenHash === tokenHash && !s.revoked);
  if (!sess || sess.expiresAtMillis <= Date.now()) {
    sendJson(req, res, 401, { ok: false, message: 'Admin session expired. Sign in again.' });
    return null;
  }
  return sess;
}

function revokeClientSessionsBy(predicate) {
  for (const s of store.clientSessions) {
    if (predicate(s)) s.revoked = true;
  }
}

function sanitizeKeyForAdmin(k) {
  const boundDevicesCount = store.devices.filter(
    (d) => d.licenseKeyId === k.id && d.status === 'ACTIVE'
  ).length;
  return {
    id: k.id,
    label: k.label,
    maxDevices: k.maxDevices,
    boundDevicesCount,
    active: Boolean(k.active),
    keyVersion: k.keyVersion,
    expiresAtMillis: k.expiresAtMillis || 0,
    createdAtMillis: k.createdAtMillis,
    keyHint: k.keyHint
  };
}

function sanitizeDeviceForAdmin(d) {
  const key = d.licenseKeyId ? store.licenseKeys.find((k) => k.id === d.licenseKeyId) : null;
  return {
    deviceHash: d.deviceHash,
    shortDeviceId: d.shortDeviceId,
    licenseKeyId: d.licenseKeyId || '',
    licenseLabel: key ? key.label : '',
    deviceModel: d.deviceModel,
    manufacturer: d.manufacturer,
    androidVersion: d.androidVersion,
    appVersion: d.appVersion,
    status: d.status,
    lastUsbMode: d.lastUsbMode || 'NONE',
    lastRootDetected: Boolean(d.lastRootDetected),
    lastSeenMillis: d.lastSeenMillis || 0,
    boundAtMillis: d.boundAtMillis || 0
  };
}

function isEnvAdminConfigured() {
  return ENV_ADMIN_PASSWORD.length >= 6;
}

function isSetupRequired() {
  return !isEnvAdminConfigured() && !store.admin;
}

// --- Request Router ---
async function handleRequest(req, res) {
  const url = new URL(req.url || '/', `http://${req.headers.host || 'localhost'}`);
  const pathname = url.pathname;
  const method = (req.method || 'GET').toUpperCase();
  const ip = getClientIp(req);

  if (method === 'OPTIONS') {
    const headers = {
      'Access-Control-Allow-Methods': 'GET, POST, PUT, PATCH, DELETE, OPTIONS',
      'Access-Control-Allow-Headers': 'Content-Type, Authorization',
      'Access-Control-Max-Age': '600'
    };
    const origin = req.headers.origin;
    if (ALLOWED_ORIGIN && origin === ALLOWED_ORIGIN) {
      headers['Access-Control-Allow-Origin'] = ALLOWED_ORIGIN;
      headers['Vary'] = 'Origin';
    }
    res.writeHead(204, headers);
    res.end();
    return;
  }

  if (method === 'GET' && pathname === '/health') {
    return sendJson(req, res, 200, { ok: true, service: 'rootx-bd-backend', timestampMillis: Date.now() });
  }

  // ==================== CLIENT ENDPOINTS (ROOTX BD) ====================
  if (method === 'POST' && pathname === '/api/license/activate') {
    if (isRateLimited(`activate:${ip}`, 15, 60_000)) {
      return sendJson(req, res, 429, { ok: false, status: 'INVALID_KEY', message: 'Too many attempts. Wait a minute.' });
    }
    const body = await readJsonBody(req);
    const rawKey = String(body.key || '').trim();
    const deviceHash = String(body.deviceHash || '').trim().toLowerCase();
    const shortDeviceId = String(body.shortDeviceId || '').trim().toUpperCase().slice(0, 24);

    if (!rawKey || !/^[a-f0-9]{64}$/.test(deviceHash)) {
      return sendJson(req, res, 400, { ok: false, status: 'INVALID_KEY', message: 'Invalid key or device identifier.' });
    }

    const cfg = configSnapshot();
    if (cfg.maintenanceMode) {
      return sendJson(req, res, 503, {
        ok: false,
        status: 'MAINTENANCE',
        message: cfg.maintenanceMessage || 'Server is under maintenance. Try again later.',
        ...cfg
      });
    }

    const existingDevice = store.devices.find((d) => d.deviceHash === deviceHash);
    if (existingDevice && existingDevice.status === 'BANNED') {
      return sendJson(req, res, 403, {
        ok: false,
        status: 'BANNED',
        message: 'This device has been banned by admin.',
        ...cfg
      });
    }

    const keyHash = sha256Hex(rawKey);
    const license = store.licenseKeys.find((k) => k.keyHash === keyHash);
    if (!license) {
      return sendJson(req, res, 401, { ok: false, status: 'INVALID_KEY', message: 'Invalid license key.', ...cfg });
    }
    if (!license.active) {
      return sendJson(req, res, 403, { ok: false, status: 'REVOKED', message: 'This license key has been disabled by admin.', ...cfg });
    }
    if (license.expiresAtMillis > 0 && license.expiresAtMillis <= Date.now()) {
      return sendJson(req, res, 403, { ok: false, status: 'EXPIRED', message: 'License key expired. Contact admin.', ...cfg });
    }

    const activeOtherDevices = store.devices.filter(
      (d) => d.licenseKeyId === license.id && d.status === 'ACTIVE' && d.deviceHash !== deviceHash
    );
    if (activeOtherDevices.length >= license.maxDevices) {
      return sendJson(req, res, 409, {
        ok: false,
        status: 'DEVICE_LIMIT',
        message: `This key is already bound to ${license.maxDevices} device(s).`,
        ...cfg
      });
    }

    const now = Date.now();
    if (existingDevice) {
      existingDevice.shortDeviceId = shortDeviceId || existingDevice.shortDeviceId;
      existingDevice.licenseKeyId = license.id;
      existingDevice.deviceModel = String(body.deviceModel || existingDevice.deviceModel || '').slice(0, 80);
      existingDevice.manufacturer = String(body.manufacturer || existingDevice.manufacturer || '').slice(0, 60);
      existingDevice.androidVersion = String(body.androidVersion || existingDevice.androidVersion || '').slice(0, 20);
      existingDevice.appVersion = String(body.appVersion || existingDevice.appVersion || '').slice(0, 24);
      existingDevice.status = 'ACTIVE';
      existingDevice.lastSeenMillis = now;
    } else {
      store.devices.push({
        deviceHash,
        shortDeviceId: shortDeviceId || deviceHash.slice(0, 12).toUpperCase(),
        licenseKeyId: license.id,
        deviceModel: String(body.deviceModel || '').slice(0, 80),
        manufacturer: String(body.manufacturer || '').slice(0, 60),
        androidVersion: String(body.androidVersion || '').slice(0, 20),
        appVersion: String(body.appVersion || '').slice(0, 24),
        status: 'ACTIVE',
        lastUsbMode: 'NONE',
        lastRootDetected: false,
        lastSeenMillis: now,
        boundAtMillis: now
      });
    }

    revokeClientSessionsBy((s) => s.deviceHash === deviceHash);
    const token = makeOpaqueToken('rx');
    const sessionExp = license.expiresAtMillis > 0
      ? Math.min(now + CLIENT_SESSION_TTL_MS, license.expiresAtMillis)
      : now + CLIENT_SESSION_TTL_MS;
    store.clientSessions.push({
      tokenHash: sha256Hex(token),
      deviceHash,
      licenseKeyId: license.id,
      keyVersion: license.keyVersion,
      expiresAtMillis: sessionExp,
      revoked: false,
      createdAtMillis: now
    });
    saveStore();

    return sendJson(req, res, 200, {
      ok: true,
      status: 'ACTIVE',
      message: 'License active',
      token,
      expiresAtMillis: license.expiresAtMillis || 0,
      ...cfg
    });
  }

  if (method === 'POST' && pathname === '/api/license/verify') {
    const token = extractBearer(req);
    const body = await readJsonBody(req);
    const deviceHash = String(body.deviceHash || '').trim().toLowerCase();
    const cfg = configSnapshot();

    if (cfg.maintenanceMode) {
      return sendJson(req, res, 503, {
        ok: false,
        status: 'MAINTENANCE',
        message: cfg.maintenanceMessage || 'Server is under maintenance.',
        ...cfg
      });
    }
    if (!token || !/^[a-f0-9]{64}$/.test(deviceHash)) {
      return sendJson(req, res, 401, { ok: false, status: 'REVOKED', message: 'Session invalid. Sign in again.', ...cfg });
    }

    const tokenHash = sha256Hex(token);
    const sess = store.clientSessions.find((s) => s.tokenHash === tokenHash && s.deviceHash === deviceHash);
    if (!sess) {
      return sendJson(req, res, 401, { ok: false, status: 'REVOKED', message: 'Session revoked. Enter key again.', ...cfg });
    }
    const dev = store.devices.find((d) => d.deviceHash === deviceHash);
    if (!dev || dev.status === 'REVOKED') {
      return sendJson(req, res, 401, { ok: false, status: 'REVOKED', message: 'This device access was removed by admin.', ...cfg });
    }
    if (dev.status === 'BANNED') {
      return sendJson(req, res, 403, { ok: false, status: 'BANNED', message: 'This device has been banned by admin.', ...cfg });
    }
    const license = store.licenseKeys.find((k) => k.id === sess.licenseKeyId);
    if (!license || !license.active) {
      return sendJson(req, res, 401, { ok: false, status: 'REVOKED', message: 'License key disabled by admin.', ...cfg });
    }
    if (license.keyVersion !== sess.keyVersion) {
      return sendJson(req, res, 401, { ok: false, status: 'KEY_CHANGED', message: 'Password/key changed by admin. Enter the new key.', ...cfg });
    }
    if (sess.revoked) {
      return sendJson(req, res, 401, { ok: false, status: 'REVOKED', message: 'Access revoked by admin.', ...cfg });
    }
    if (license.expiresAtMillis > 0 && license.expiresAtMillis <= Date.now()) {
      return sendJson(req, res, 403, { ok: false, status: 'EXPIRED', message: 'License expired. Contact admin.', ...cfg });
    }
    if (sess.expiresAtMillis <= Date.now()) {
      return sendJson(req, res, 401, { ok: false, status: 'EXPIRED', message: 'Session expired. Re-activate your key.', ...cfg });
    }

    dev.appVersion = String(body.appVersion || dev.appVersion || '').slice(0, 24);
    dev.lastSeenMillis = Date.now();
    saveStore();

    return sendJson(req, res, 200, {
      ok: true,
      status: 'ACTIVE',
      message: 'License active',
      token,
      expiresAtMillis: license.expiresAtMillis || 0,
      ...cfg
    });
  }

  if (method === 'POST' && pathname === '/api/device/heartbeat') {
    const token = extractBearer(req);
    const body = await readJsonBody(req);
    const deviceHash = String(body.deviceHash || '').trim().toLowerCase();
    if (!token || !/^[a-f0-9]{64}$/.test(deviceHash)) {
      return sendJson(req, res, 401, { ok: false, message: 'Unauthorized' });
    }
    const tokenHash = sha256Hex(token);
    const sess = store.clientSessions.find((s) => s.tokenHash === tokenHash && s.deviceHash === deviceHash && !s.revoked);
    if (!sess) return sendJson(req, res, 401, { ok: false, message: 'Invalid session' });

    const dev = store.devices.find((d) => d.deviceHash === deviceHash && d.status === 'ACTIVE');
    if (!dev) return sendJson(req, res, 403, { ok: false, message: 'Device inactive' });

    dev.lastUsbMode = String(body.usbMode || 'NONE').slice(0, 40);
    dev.lastRootDetected = Boolean(body.rootDetected);
    dev.appVersion = String(body.appVersion || dev.appVersion || '').slice(0, 24);
    dev.lastSeenMillis = Date.now();
    saveStore();
    return sendJson(req, res, 200, { ok: true });
  }

  // ==================== ADMIN AUTH ENDPOINTS ====================
  if (method === 'GET' && pathname === '/api/admin/bootstrap-status') {
    return sendJson(req, res, 200, {
      ok: true,
      setupRequired: isSetupRequired(),
      envManaged: isEnvAdminConfigured(),
      usernameHint: ENV_ADMIN_USERNAME
    });
  }

  if (method === 'POST' && pathname === '/api/admin/setup') {
    if (isRateLimited(`setup:${ip}`, 10, 60_000)) {
      return sendJson(req, res, 429, { ok: false, message: 'Too many requests. Wait a minute.' });
    }
    if (!isSetupRequired()) {
      return sendJson(req, res, 409, { ok: false, message: 'Admin account is already configured.' });
    }
    const body = await readJsonBody(req);
    const username = String(body.username || '').trim();
    const password = String(body.password || '');
    if (!/^[a-zA-Z0-9_.-]{3,32}$/.test(username) || password.length < 8) {
      return sendJson(req, res, 400, { ok: false, message: 'Username (3-32 chars) and strong password (min 8 chars) required.' });
    }
    const now = Date.now();
    store.admin = {
      id: crypto.randomUUID(),
      username,
      passwordHash: hashPassword(password),
      createdAtMillis: now
    };
    const token = makeOpaqueToken('adm');
    const exp = now + ADMIN_SESSION_TTL_MS;
    store.adminSessions.push({
      tokenHash: sha256Hex(token),
      adminId: store.admin.id,
      username,
      expiresAtMillis: exp,
      revoked: false,
      createdAtMillis: now
    });
    addAudit(username, 'ADMIN_SETUP', username, 'First-run admin credential claimed.');
    saveStore();
    return sendJson(req, res, 201, { ok: true, token, username, expiresAtMillis: exp });
  }

  if (method === 'POST' && pathname === '/api/admin/login') {
    if (isRateLimited(`login:${ip}`, 10, 60_000)) {
      return sendJson(req, res, 429, { ok: false, message: 'Too many login attempts. Wait a minute.' });
    }
    if (isSetupRequired()) {
      return sendJson(req, res, 409, { ok: false, message: 'First-run setup required. Tap Check Server Status.' });
    }
    const body = await readJsonBody(req);
    const username = String(body.username || '').trim();
    const password = String(body.password || '');

    let valid = false;
    let adminId = 'env-admin';
    if (isEnvAdminConfigured()) {
      valid = constantTimeStringMatch(username, ENV_ADMIN_USERNAME) &&
        constantTimeStringMatch(password, ENV_ADMIN_PASSWORD);
    } else if (store.admin) {
      adminId = store.admin.id;
      valid = constantTimeStringMatch(username, store.admin.username) &&
        verifyPasswordHash(password, store.admin.passwordHash);
    }
    if (!valid) {
      return sendJson(req, res, 401, { ok: false, message: 'Invalid admin username or password.' });
    }

    const now = Date.now();
    const token = makeOpaqueToken('adm');
    const exp = now + ADMIN_SESSION_TTL_MS;
    store.adminSessions.push({
      tokenHash: sha256Hex(token),
      adminId,
      username,
      expiresAtMillis: exp,
      revoked: false,
      createdAtMillis: now
    });
    addAudit(username, 'ADMIN_LOGIN', username, `IP ${ip}`);
    saveStore();
    return sendJson(req, res, 200, { ok: true, token, username, expiresAtMillis: exp });
  }

  if (method === 'POST' && pathname === '/api/admin/logout') {
    const sess = requireAdmin(req, res);
    if (!sess) return;
    sess.revoked = true;
    addAudit(sess.username, 'ADMIN_LOGOUT', sess.username, 'Signed out.');
    saveStore();
    return sendJson(req, res, 200, { ok: true });
  }

  // ==================== PROTECTED ADMIN ENDPOINTS ====================
  if (method === 'GET' && pathname === '/api/admin/summary') {
    if (!requireAdmin(req, res)) return;
    return sendJson(req, res, 200, {
      ok: true,
      totalKeys: store.licenseKeys.length,
      activeKeys: store.licenseKeys.filter((k) => k.active).length,
      totalDevices: store.devices.length,
      activeDevices: store.devices.filter((d) => d.status === 'ACTIVE').length,
      bannedDevices: store.devices.filter((d) => d.status === 'BANNED').length,
      revokedDevices: store.devices.filter((d) => d.status === 'REVOKED').length,
      maintenanceMode: Boolean(store.config.maintenanceMode),
      latestVersion: String(store.config.latestVersion || '1.0'),
      disabledFeaturesCount: (store.config.disabledFeatures || []).length
    });
  }

  if (method === 'GET' && pathname === '/api/admin/keys') {
    if (!requireAdmin(req, res)) return;
    return sendJson(req, res, 200, { ok: true, keys: store.licenseKeys.map(sanitizeKeyForAdmin) });
  }

  if (method === 'POST' && pathname === '/api/admin/keys') {
    const sess = requireAdmin(req, res);
    if (!sess) return;
    const body = await readJsonBody(req);
    const rawKey = String(body.key || '').trim();
    if (rawKey.length < 4) {
      return sendJson(req, res, 400, { ok: false, message: 'Key must be at least 4 characters.' });
    }
    const keyHash = sha256Hex(rawKey);
    if (store.licenseKeys.some((k) => k.keyHash === keyHash)) {
      return sendJson(req, res, 409, { ok: false, message: 'This key already exists.' });
    }
    const maxDevices = Math.max(1, Math.min(500, Number(body.maxDevices || 1)));
    const expiresAtMillis = Math.max(0, Number(body.expiresAtMillis || 0));
    const entry = {
      id: crypto.randomUUID(),
      keyHash,
      keyHint: maskKeyHint(rawKey),
      label: String(body.label || '').trim().slice(0, 80),
      maxDevices,
      active: true,
      expiresAtMillis,
      keyVersion: 1,
      createdAtMillis: Date.now()
    };
    store.licenseKeys.unshift(entry);
    addAudit(sess.username, 'KEY_CREATE', entry.label || entry.id.slice(0, 8), `maxDevices=${maxDevices}`);
    saveStore();
    return sendJson(req, res, 201, { ok: true, key: sanitizeKeyForAdmin(entry) });
  }

  const keyPatchMatch = pathname.match(/^\/api\/admin\/keys\/([^/]+)$/);
  if (keyPatchMatch && (method === 'PATCH' || method === 'DELETE')) {
    const sess = requireAdmin(req, res);
    if (!sess) return;
    const keyId = decodeURIComponent(keyPatchMatch[1]);
    const idx = store.licenseKeys.findIndex((k) => k.id === keyId);
    if (idx === -1) return sendJson(req, res, 404, { ok: false, message: 'Key not found.' });
    const entry = store.licenseKeys[idx];

    if (method === 'DELETE') {
      revokeClientSessionsBy((s) => s.licenseKeyId === entry.id);
      for (const d of store.devices) {
        if (d.licenseKeyId === entry.id) {
          d.licenseKeyId = null;
          if (d.status === 'ACTIVE') d.status = 'REVOKED';
        }
      }
      store.licenseKeys.splice(idx, 1);
      addAudit(sess.username, 'KEY_DELETE', entry.label || entry.id.slice(0, 8), 'Revoked bound sessions.');
      saveStore();
      return sendJson(req, res, 200, { ok: true });
    }

    const body = await readJsonBody(req);
    const changes = [];
    if (typeof body.newKey === 'string' && body.newKey.trim().length >= 4) {
      const nextHash = sha256Hex(body.newKey.trim());
      if (store.licenseKeys.some((k) => k.id !== entry.id && k.keyHash === nextHash)) {
        return sendJson(req, res, 409, { ok: false, message: 'New key matches another existing key.' });
      }
      entry.keyHash = nextHash;
      entry.keyHint = maskKeyHint(body.newKey.trim());
      entry.keyVersion += 1;
      changes.push(`rotated->v${entry.keyVersion}`);
    }
    if (typeof body.label === 'string') {
      entry.label = body.label.trim().slice(0, 80);
      changes.push('label');
    }
    if (body.maxDevices !== undefined) {
      entry.maxDevices = Math.max(1, Math.min(500, Number(body.maxDevices)));
      changes.push(`max=${entry.maxDevices}`);
    }
    if (typeof body.active === 'boolean') {
      entry.active = body.active;
      if (!entry.active) revokeClientSessionsBy((s) => s.licenseKeyId === entry.id);
      changes.push(entry.active ? 'enabled' : 'disabled');
    }
    if (body.expiresAtMillis !== undefined) {
      entry.expiresAtMillis = Math.max(0, Number(body.expiresAtMillis));
      changes.push('expiry');
    }
    addAudit(
      sess.username,
      typeof body.newKey === 'string' ? 'KEY_ROTATE' : 'KEY_UPDATE',
      entry.label || entry.id.slice(0, 8),
      changes.join(', ')
    );
    saveStore();
    return sendJson(req, res, 200, { ok: true, key: sanitizeKeyForAdmin(entry) });
  }

  if (method === 'GET' && pathname === '/api/admin/devices') {
    if (!requireAdmin(req, res)) return;
    return sendJson(req, res, 200, { ok: true, devices: store.devices.map(sanitizeDeviceForAdmin) });
  }

  const devRemoveMatch = pathname.match(/^\/api\/admin\/devices\/([^/]+)\/remove$/);
  if (devRemoveMatch && method === 'POST') {
    const sess = requireAdmin(req, res);
    if (!sess) return;
    const deviceHash = decodeURIComponent(devRemoveMatch[1]).toLowerCase();
    const dev = store.devices.find((d) => d.deviceHash === deviceHash);
    if (!dev) return sendJson(req, res, 404, { ok: false, message: 'Device not found.' });
    dev.licenseKeyId = null;
    if (dev.status !== 'BANNED') dev.status = 'REVOKED';
    revokeClientSessionsBy((s) => s.deviceHash === deviceHash);
    addAudit(sess.username, 'DEVICE_REMOVE', dev.shortDeviceId, 'Unbound key & revoked session.');
    saveStore();
    return sendJson(req, res, 200, { ok: true });
  }

  const devBanMatch = pathname.match(/^\/api\/admin\/devices\/([^/]+)\/ban$/);
  if (devBanMatch && method === 'POST') {
    const sess = requireAdmin(req, res);
    if (!sess) return;
    const deviceHash = decodeURIComponent(devBanMatch[1]).toLowerCase();
    const dev = store.devices.find((d) => d.deviceHash === deviceHash);
    if (!dev) return sendJson(req, res, 404, { ok: false, message: 'Device not found.' });
    const body = await readJsonBody(req);
    const banned = body.banned !== false;
    dev.status = banned ? 'BANNED' : (dev.licenseKeyId ? 'ACTIVE' : 'REVOKED');
    if (banned) {
      revokeClientSessionsBy((s) => s.deviceHash === deviceHash);
    }
    addAudit(sess.username, banned ? 'DEVICE_BAN' : 'DEVICE_UNBAN', dev.shortDeviceId, `status=${dev.status}`);
    saveStore();
    return sendJson(req, res, 200, { ok: true, status: dev.status });
  }

  if (method === 'GET' && pathname === '/api/admin/config') {
    if (!requireAdmin(req, res)) return;
    return sendJson(req, res, 200, { ok: true, ...configSnapshot(), updatedAtMillis: store.config.updatedAtMillis || 0 });
  }

  if (method === 'PUT' && pathname === '/api/admin/config') {
    const sess = requireAdmin(req, res);
    if (!sess) return;
    const body = await readJsonBody(req);
    const nextDisabled = Array.isArray(body.disabledFeatures)
      ? body.disabledFeatures.map((v) => String(v).trim().toLowerCase()).filter((v) => VALID_FEATURE_KEYS.has(v))
      : store.config.disabledFeatures;
    store.config = {
      maintenanceMode: Boolean(body.maintenanceMode),
      maintenanceMessage: String(body.maintenanceMessage || '').trim().slice(0, 200),
      latestVersion: String(body.latestVersion || '1.0').trim().slice(0, 24) || '1.0',
      disabledFeatures: Array.from(new Set(nextDisabled)),
      updatedAtMillis: Date.now()
    };
    addAudit(
      sess.username,
      'CONFIG_UPDATE',
      'app_config',
      `maintenance=${store.config.maintenanceMode}, disabled=${store.config.disabledFeatures.length}`
    );
    saveStore();
    return sendJson(req, res, 200, { ok: true, ...configSnapshot(), updatedAtMillis: store.config.updatedAtMillis });
  }

  if (method === 'GET' && pathname === '/api/admin/audit-logs') {
    if (!requireAdmin(req, res)) return;
    return sendJson(req, res, 200, { ok: true, logs: store.auditLogs });
  }

  return sendJson(req, res, 404, { ok: false, message: 'Endpoint not found.' });
}

function createServer() {
  return http.createServer((req, res) => {
    handleRequest(req, res).catch((err) => {
      if (err && err.message === 'PAYLOAD_TOO_LARGE') {
        return sendJson(req, res, 413, { ok: false, message: 'Payload too large.' });
      }
      if (err && err.message === 'INVALID_JSON') {
        return sendJson(req, res, 400, { ok: false, message: 'Invalid JSON body.' });
      }
      return sendJson(req, res, 500, { ok: false, message: 'Internal server error.' });
    });
  });
}

if (require.main === module) {
  const server = createServer();
  server.listen(PORT, HOST, () => {
    console.log(`ROOTX BD backend listening on http://${HOST}:${PORT} (setupRequired=${isSetupRequired()})`);
  });
}

module.exports = { createServer };
