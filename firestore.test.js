const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const ADMIN_UID = "admin_siam_uid";
const ADMIN_EMAIL = "mdsiam01725576@gmail.com";
const USER1_UID = "user_one_uid";
const USER2_UID = "user_two_uid";
const KEY_HASH_1 = "1".repeat(64);
const KEY_HASH_2 = "2".repeat(64);
const DEV_HASH_1 = "a".repeat(64);
const DEV_HASH_2 = "b".repeat(64);

const [emulatorHost, emulatorPortStr] = (process.env.FIRESTORE_EMULATOR_HOST || "127.0.0.1:8085").split(":");
const emulatorPort = parseInt(emulatorPortStr, 10);

before(async () => {
  const rules = fs.readFileSync("./firestore.rules", "utf8");
  testEnv = await initializeTestEnvironment({
    projectId: PROJECT_ID,
    firestore: {
      rules,
      host: emulatorHost,
      port: emulatorPort,
    },
  });
});

after(async () => {
  if (testEnv) await testEnv.cleanup();
});

beforeEach(async () => {
  if (testEnv) await testEnv.clearFirestore();
});

function adminCtx() {
  return testEnv.authenticatedContext(ADMIN_UID, {
    email: ADMIN_EMAIL,
    email_verified: true,
  });
}

function spoofedAdminCtx() {
  return testEnv.authenticatedContext("evil_uid", {
    email: ADMIN_EMAIL,
    email_verified: false,
  });
}

test("Unauthenticated users are denied all access", async () => {
  const db = testEnv.unauthenticatedContext().firestore();
  await assertFails(db.collection("appConfig").doc("main").get());
  await assertFails(db.collection("licenseKeys").get());
  await assertFails(db.collection("keyLookups").doc(KEY_HASH_1).get());
  await assertFails(db.collection("devices").doc(DEV_HASH_1).get());
});

test("Spoofed unverified admin email is rejected", async () => {
  const db = spoofedAdminCtx().firestore();
  await assertFails(db.collection("licenseKeys").get());
  await assertFails(
    db.collection("appConfig").doc("main").set({
      maintenanceMode: true,
      maintenanceMessage: "Hacked",
      latestVersion: "9.9",
      disabledFeatures: [],
      updatedAt: new Date(Date.now() - 1000),
    })
  );
});

test("Verified admin creates config, key, lookup, and audit log", async () => {
  const db = adminCtx().firestore();
  const ts = new Date(Date.now() - 1000);

  await assertSucceeds(
    db.collection("appConfig").doc("main").set({
      maintenanceMode: false,
      maintenanceMessage: "",
      latestVersion: "1.0",
      disabledFeatures: [],
      updatedAt: ts,
    })
  );

  await assertSucceeds(
    db.collection("licenseKeys").doc("key_1").set({
      keyHash: KEY_HASH_1,
      keyHint: "ROOT••••1111",
      label: "Buyer 1",
      maxDevices: 1,
      active: true,
      keyVersion: 1,
      expiresAtMillis: 0,
      createdAt: ts,
      updatedAt: ts,
    })
  );

  await assertSucceeds(
    db.collection("keyLookups").doc(KEY_HASH_1).set({
      keyId: "key_1",
      keyHint: "ROOT••••1111",
      label: "Buyer 1",
      active: true,
      maxDevices: 1,
      keyVersion: 1,
      expiresAtMillis: 0,
      boundDeviceHash: "",
      boundUserId: "",
      updatedAt: ts,
    })
  );

  await assertSucceeds(
    db.collection("auditLogs").doc("log_1").set({
      adminUid: ADMIN_UID,
      adminEmail: ADMIN_EMAIL,
      action: "KEY_CREATE",
      target: "Buyer 1",
      detail: "1 device",
      createdAt: ts,
    })
  );

  // Audit logs are immutable
  await assertFails(db.collection("auditLogs").doc("log_1").delete());
});

test("Strict 1-Key-1-Device binding blocks second device and blocks listing keys", async () => {
  const ts = new Date(Date.now() - 5000);
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    await ctx.firestore().collection("keyLookups").doc(KEY_HASH_1).set({
      keyId: "key_1",
      keyHint: "ROOT••••1111",
      label: "Buyer 1",
      active: true,
      maxDevices: 1,
      keyVersion: 1,
      expiresAtMillis: 0,
      boundDeviceHash: "",
      boundUserId: "",
      updatedAt: ts,
    });
  });

  const u1 = testEnv.authenticatedContext(USER1_UID, { email: "u1@example.com", email_verified: true }).firestore();
  const u2 = testEnv.authenticatedContext(USER2_UID, { email: "u2@example.com", email_verified: true }).firestore();

  // Regular users cannot list keys or keyLookups
  await assertFails(u1.collection("licenseKeys").get());
  await assertFails(u1.collection("keyLookups").get());

  // User 1 claims free key lookup & creates device doc
  await assertSucceeds(
    u1.collection("keyLookups").doc(KEY_HASH_1).update({
      boundDeviceHash: DEV_HASH_1,
      boundUserId: USER1_UID,
      updatedAt: new Date(Date.now() - 1000),
    })
  );
  await assertSucceeds(
    u1.collection("devices").doc(DEV_HASH_1).set({
      userId: USER1_UID,
      userEmail: "u1@example.com",
      shortDeviceId: "AAAA-BBBB-CCCC",
      licenseKeyId: "key_1",
      keyHash: KEY_HASH_1,
      keyVersion: 1,
      deviceModel: "POCO F6",
      manufacturer: "Xiaomi",
      androidVersion: "15",
      appVersion: "1.0",
      status: "ACTIVE",
      lastUsbMode: "NONE",
      lastRootDetected: false,
      createdAt: ts,
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // User 2 CANNOT hijack User 1's bound key or read User 1's device
  await assertFails(
    u2.collection("keyLookups").doc(KEY_HASH_1).update({
      boundDeviceHash: DEV_HASH_2,
      boundUserId: USER2_UID,
      updatedAt: new Date(Date.now() - 500),
    })
  );
  await assertFails(u2.collection("devices").doc(DEV_HASH_1).get());
  await assertFails(u2.collection("devices").get());

  // User 2 CAN query only their own devices
  await assertSucceeds(u2.collection("devices").where("userId", "==", USER2_UID).get());

  // Heartbeat update by owner succeeds; future timestamp fails
  await assertSucceeds(
    u1.collection("devices").doc(DEV_HASH_1).update({
      lastUsbMode: "FASTBOOT",
      lastRootDetected: true,
      appVersion: "1.0",
      updatedAt: new Date(Date.now() - 500),
    })
  );
  await assertFails(
    u1.collection("devices").doc(DEV_HASH_1).update({
      lastUsbMode: "ADB",
      updatedAt: new Date(Date.now() + 60000),
    })
  );
});

test("Banned device cannot re-activate itself", async () => {
  const ts = new Date(Date.now() - 5000);
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    const db = ctx.firestore();
    await db.collection("keyLookups").doc(KEY_HASH_2).set({
      keyId: "key_2",
      keyHint: "ROOT••••2222",
      label: "Buyer 2",
      active: true,
      maxDevices: 1,
      keyVersion: 1,
      expiresAtMillis: 0,
      boundDeviceHash: DEV_HASH_1,
      boundUserId: USER1_UID,
      updatedAt: ts,
    });
    await db.collection("devices").doc(DEV_HASH_1).set({
      userId: USER1_UID,
      userEmail: "u1@example.com",
      shortDeviceId: "AAAA-BBBB-CCCC",
      licenseKeyId: "key_2",
      keyHash: KEY_HASH_2,
      keyVersion: 1,
      status: "BANNED",
      createdAt: ts,
      updatedAt: ts,
    });
  });

  const u1 = testEnv.authenticatedContext(USER1_UID).firestore();
  await assertFails(
    u1.collection("devices").doc(DEV_HASH_1).update({
      status: "ACTIVE",
      updatedAt: new Date(Date.now() - 500),
    })
  );
});
