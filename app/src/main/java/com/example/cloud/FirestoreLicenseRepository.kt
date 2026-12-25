package com.example.cloud

import android.content.Context
import android.os.Build
import com.example.BuildConfig
import com.example.R
import com.example.security.RemoteLicenseClient
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.Source
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await
import java.security.MessageDigest
import java.util.UUID

/**
 * Single source of truth for cloud license verification and in-app Owner Admin operations.
 * Always connects to the provisioned named database (R.string.firestore_database_id).
 */
class FirestoreLicenseRepository(private val db: FirebaseFirestore) {

    constructor(context: Context) : this(
        FirebaseFirestore.getInstance(
            context.applicationContext.getString(R.string.firestore_database_id)
        )
    )

    private val auth = Firebase.auth

    private fun requireUserId(): String =
        auth.currentUser?.uid
            ?: throw IllegalStateException("Please sign in with Google first.")

    private fun sha256Hex(raw: String): String {
        val bytes = MessageDigest.getInstance("SHA-256").digest(raw.trim().toByteArray(Charsets.UTF_8))
        return bytes.joinToString("") { "%02x".format(it) }
    }

    private fun maskKeyHint(raw: String): String {
        val clean = raw.trim()
        return if (clean.length <= 4) "••••" else "${clean.take(4)}••••${clean.takeLast(3)}"
    }

    private fun sanitizeId(raw: String): String =
        raw.replace(Regex("[^a-zA-Z0-9_\\-]"), "").take(120).ifBlank { UUID.randomUUID().toString() }

    // ==================== CLIENT LICENSE METHODS ====================

    suspend fun fetchAppConfig(fromServerOnly: Boolean = true): CloudAppConfig {
        return try {
            val source = if (fromServerOnly) Source.SERVER else Source.DEFAULT
            val snap = db.collection("appConfig").document("main").get(source).await()
            if (snap.exists()) {
                snap.toObject(CloudAppConfig::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                    ?: CloudAppConfig()
            } else {
                CloudAppConfig()
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.GET, "appConfig/main")
            CloudAppConfig()
        }
    }

    suspend fun activateWithCloudKey(context: Context, rawKey: String): CloudLicenseCheckResult {
        val trimmed = rawKey.trim()
        if (trimmed.length < 4) {
            return CloudLicenseCheckResult(false, "INVALID_KEY", "Enter a valid license key.")
        }
        val user = auth.currentUser
            ?: return CloudLicenseCheckResult(false, "AUTH_REQUIRED", "Sign in with Google first.")

        val keyHash = sha256Hex(trimmed)
        val deviceHash = RemoteLicenseClient.deviceHash(context)
        val shortId = RemoteLicenseClient.shortDeviceId(context)

        return try {
            val cfg = fetchAppConfig(fromServerOnly = true)
            if (cfg.maintenanceMode && !isOwnerAdminUser(user)) {
                return CloudLicenseCheckResult(
                    ok = false,
                    status = "MAINTENANCE",
                    message = cfg.maintenanceMessage.ifBlank { "Server is under maintenance." },
                    maintenanceMode = true,
                    latestVersion = cfg.latestVersion,
                    disabledFeatures = cfg.disabledFeatures,
                    shouldForceLock = true
                )
            }

            // Always read live server state so local cache edits cannot bypass bans or device locks
            val devRef = db.collection("devices").document(deviceHash)
            val existingDevSnap = devRef.get(Source.SERVER).await()
            if (existingDevSnap.exists() && existingDevSnap.getString("status") == "BANNED") {
                return CloudLicenseCheckResult(
                    ok = false,
                    status = "BANNED",
                    message = "This device has been banned by admin.",
                    shouldForceLock = true
                )
            }

            val lookupRef = db.collection("keyLookups").document(keyHash)
            val lookupSnap = lookupRef.get(Source.SERVER).await()
            if (!lookupSnap.exists()) {
                return CloudLicenseCheckResult(false, "INVALID_KEY", "Invalid license key.")
            }
            val active = lookupSnap.getBoolean("active") ?: false
            if (!active) {
                return CloudLicenseCheckResult(false, "REVOKED", "This key was disabled by admin.")
            }
            val expiresAt = (lookupSnap.get("expiresAtMillis") as? Number)?.toLong() ?: 0L
            if (expiresAt > 0L && expiresAt <= System.currentTimeMillis()) {
                return CloudLicenseCheckResult(false, "EXPIRED", "This license key has expired.")
            }
            val keyId = lookupSnap.getString("keyId").orEmpty()
            val keyVersion = (lookupSnap.get("keyVersion") as? Number)?.toLong() ?: 1L
            val maxDevices = (lookupSnap.get("maxDevices") as? Number)?.toInt() ?: 1
            val boundDeviceHash = lookupSnap.getString("boundDeviceHash").orEmpty()
            @Suppress("UNCHECKED_CAST")
            val boundList = (lookupSnap.get("boundDeviceHashes") as? List<String>).orEmpty().toMutableList()

            if (maxDevices <= 1) {
                if (boundDeviceHash.isNotEmpty() && boundDeviceHash != deviceHash) {
                    return CloudLicenseCheckResult(
                        ok = false,
                        status = "DEVICE_LIMIT",
                        message = "This key is already bound to another device (1 Key = 1 Device)."
                    )
                }
                lookupRef.update(
                    mapOf(
                        "boundDeviceHash" to deviceHash,
                        "boundUserId" to user.uid,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            } else {
                val alreadyIn = boundList.contains(deviceHash) || boundDeviceHash == deviceHash
                if (!alreadyIn && maxDevices < 500 && boundList.size >= maxDevices) {
                    return CloudLicenseCheckResult(
                        ok = false,
                        status = "DEVICE_LIMIT",
                        message = "User limit reached (${boundList.size}/$maxDevices devices)."
                    )
                }
                if (!boundList.contains(deviceHash) && boundList.size < 500) {
                    boundList.add(deviceHash)
                }
                lookupRef.update(
                    mapOf(
                        "boundDeviceHash" to (boundDeviceHash.ifEmpty { deviceHash }),
                        "boundDeviceHashes" to boundList,
                        "boundUserId" to user.uid,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            }

            if (!existingDevSnap.exists()) {
                devRef.set(
                    mapOf(
                        "userId" to user.uid,
                        "userEmail" to (user.email.orEmpty().take(128)),
                        "shortDeviceId" to shortId,
                        "licenseKeyId" to keyId,
                        "keyHash" to keyHash,
                        "keyVersion" to keyVersion,
                        "deviceModel" to (Build.MODEL.orEmpty().take(80)),
                        "manufacturer" to (Build.MANUFACTURER.orEmpty().take(60)),
                        "androidVersion" to (Build.VERSION.RELEASE.orEmpty().take(24)),
                        "appVersion" to BuildConfig.VERSION_NAME.take(24),
                        "status" to "ACTIVE",
                        "lastUsbMode" to "NONE",
                        "lastRootDetected" to false,
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            } else {
                devRef.update(
                    mapOf(
                        "licenseKeyId" to keyId,
                        "keyHash" to keyHash,
                        "keyVersion" to keyVersion,
                        "status" to "ACTIVE",
                        "userEmail" to (user.email.orEmpty().take(128)),
                        "deviceModel" to (Build.MODEL.orEmpty().take(80)),
                        "manufacturer" to (Build.MANUFACTURER.orEmpty().take(60)),
                        "androidVersion" to (Build.VERSION.RELEASE.orEmpty().take(24)),
                        "appVersion" to BuildConfig.VERSION_NAME.take(24),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            }

            CloudLicenseCheckResult(
                ok = true,
                status = "ACTIVE",
                message = "License active (1 Key = 1 Device)",
                keyHash = keyHash,
                keyVersion = keyVersion,
                expiresAtMillis = expiresAt,
                maintenanceMode = cfg.maintenanceMode,
                latestVersion = cfg.latestVersion,
                disabledFeatures = cfg.disabledFeatures
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, "keyLookups/$keyHash")
            CloudLicenseCheckResult(
                ok = false,
                status = "ERROR",
                message = e.localizedMessage ?: "Cloud verification failed."
            )
        }
    }

    suspend fun verifyBoundDevice(
        context: Context,
        storedKeyHash: String,
        storedKeyVersion: Long
    ): CloudLicenseCheckResult {
        val user = auth.currentUser
            ?: return CloudLicenseCheckResult(false, "REVOKED", "Please sign in with Google.", shouldForceLock = true)

        // Verified owner admin is never locked out by license checks
        if (isOwnerAdminUser(user)) {
            val cfg = fetchAppConfig(fromServerOnly = true)
            return CloudLicenseCheckResult(
                ok = true,
                status = "OWNER_ADMIN",
                message = "Owner Admin Access",
                latestVersion = cfg.latestVersion,
                disabledFeatures = emptyList()
            )
        }

        val deviceHash = RemoteLicenseClient.deviceHash(context)
        return try {
            val cfg = fetchAppConfig(fromServerOnly = true)
            if (cfg.maintenanceMode) {
                return CloudLicenseCheckResult(
                    ok = false,
                    status = "MAINTENANCE",
                    message = cfg.maintenanceMessage.ifBlank { "Server is under maintenance." },
                    maintenanceMode = true,
                    latestVersion = cfg.latestVersion,
                    disabledFeatures = cfg.disabledFeatures,
                    shouldForceLock = true
                )
            }

            val devSnap = db.collection("devices").document(deviceHash).get(Source.SERVER).await()
            if (!devSnap.exists()) {
                return CloudLicenseCheckResult(
                    ok = false,
                    status = "REVOKED",
                    message = "Device not registered. Activate a key.",
                    shouldForceLock = true
                )
            }
            val devStatus = devSnap.getString("status").orEmpty()
            if (devStatus == "BANNED") {
                return CloudLicenseCheckResult(
                    ok = false,
                    status = "BANNED",
                    message = "This device has been banned by admin.",
                    shouldForceLock = true
                )
            }
            if (devStatus == "REVOKED") {
                return CloudLicenseCheckResult(
                    ok = false,
                    status = "REVOKED",
                    message = "This device was removed by admin.",
                    shouldForceLock = true
                )
            }

            if (storedKeyHash.length != 64) {
                return CloudLicenseCheckResult(false, "REVOKED", "Key missing. Re-activate.", shouldForceLock = true)
            }
            val lookupSnap = db.collection("keyLookups").document(storedKeyHash).get(Source.SERVER).await()
            if (!lookupSnap.exists()) {
                return CloudLicenseCheckResult(
                    ok = false,
                    status = "KEY_CHANGED",
                    message = "Key was removed or rotated. Enter your new key.",
                    shouldForceLock = true
                )
            }
            if (lookupSnap.getBoolean("active") != true) {
                return CloudLicenseCheckResult(
                    ok = false,
                    status = "REVOKED",
                    message = "This license key was disabled by admin.",
                    shouldForceLock = true
                )
            }
            val liveVersion = (lookupSnap.get("keyVersion") as? Number)?.toLong() ?: 1L
            if (liveVersion != storedKeyVersion) {
                return CloudLicenseCheckResult(
                    ok = false,
                    status = "KEY_CHANGED",
                    message = "Key rotated by admin. Enter the new key.",
                    shouldForceLock = true
                )
            }
            val expiresAt = (lookupSnap.get("expiresAtMillis") as? Number)?.toLong() ?: 0L
            if (expiresAt > 0L && expiresAt <= System.currentTimeMillis()) {
                return CloudLicenseCheckResult(
                    ok = false,
                    status = "EXPIRED",
                    message = "License expired. Contact admin.",
                    shouldForceLock = true
                )
            }
            val maxDevices = (lookupSnap.get("maxDevices") as? Number)?.toInt() ?: 1
            val boundHash = lookupSnap.getString("boundDeviceHash").orEmpty()
            @Suppress("UNCHECKED_CAST")
            val boundList = (lookupSnap.get("boundDeviceHashes") as? List<String>).orEmpty()
            val isAuthorizedDevice = if (maxDevices <= 1) {
                boundHash == deviceHash
            } else {
                boundHash == deviceHash || boundList.contains(deviceHash)
            }
            if (!isAuthorizedDevice) {
                return CloudLicenseCheckResult(
                    ok = false,
                    status = "REVOKED",
                    message = "Device was unbound by admin.",
                    shouldForceLock = true
                )
            }

            CloudLicenseCheckResult(
                ok = true,
                status = "ACTIVE",
                message = "Verified",
                keyHash = storedKeyHash,
                keyVersion = liveVersion,
                expiresAtMillis = expiresAt,
                latestVersion = cfg.latestVersion,
                disabledFeatures = cfg.disabledFeatures
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            val fe = generateSequence<Throwable>(e) { it.cause }
                .filterIsInstance<FirebaseFirestoreException>()
                .firstOrNull()
            val denied = fe?.code == FirebaseFirestoreException.Code.PERMISSION_DENIED ||
                fe?.code == FirebaseFirestoreException.Code.UNAUTHENTICATED
            handleFirestoreError(fe ?: e, OperationType.GET, "devices/$deviceHash")
            CloudLicenseCheckResult(
                ok = false,
                status = if (denied) "REVOKED" else "NETWORK_ERROR",
                message = if (denied) "Access denied by server. Please sign in again."
                else "Active internet required to verify license.",
                shouldForceLock = denied
            )
        }
    }

    /**
     * Real-time server guard for non-owner active sessions:
     * immediately locks the device out if banned, revoked, key rotated/disabled, or maintenance toggled.
     */
    fun observeLiveLicenseGuard(
        context: Context,
        storedKeyHash: String,
        storedKeyVersion: Long
    ): Flow<CloudLicenseCheckResult> = flow {
        val uid = requireUserId()
        val deviceHash = RemoteLicenseClient.deviceHash(context)
        val configFlow = db.collection("appConfig").document("main").snapshots()
        val deviceFlow = db.collection("devices").document(deviceHash).snapshots()
        val keyFlow = db.collection("keyLookups").document(storedKeyHash).snapshots()

        emitAll(
            combine(configFlow, deviceFlow, keyFlow) { cfgSnap, devSnap, keySnap ->
                val cfg = if (cfgSnap.exists()) {
                    cfgSnap.toObject(CloudAppConfig::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        ?: CloudAppConfig()
                } else CloudAppConfig()

                when {
                    cfg.maintenanceMode -> CloudLicenseCheckResult(
                        ok = false,
                        status = "MAINTENANCE",
                        message = cfg.maintenanceMessage.ifBlank { "Server is under maintenance." },
                        maintenanceMode = true,
                        shouldForceLock = true
                    )
                    !devSnap.exists() -> CloudLicenseCheckResult(
                        ok = false,
                        status = "REVOKED",
                        message = "Device removed by admin.",
                        shouldForceLock = true
                    )
                    devSnap.getString("status") == "BANNED" -> CloudLicenseCheckResult(
                        ok = false,
                        status = "BANNED",
                        message = "This device has been banned by admin.",
                        shouldForceLock = true
                    )
                    devSnap.getString("status") == "REVOKED" -> CloudLicenseCheckResult(
                        ok = false,
                        status = "REVOKED",
                        message = "This device was revoked by admin.",
                        shouldForceLock = true
                    )
                    !keySnap.exists() -> CloudLicenseCheckResult(
                        ok = false,
                        status = "KEY_CHANGED",
                        message = "Key removed or changed by admin.",
                        shouldForceLock = true
                    )
                    keySnap.getBoolean("active") != true -> CloudLicenseCheckResult(
                        ok = false,
                        status = "REVOKED",
                        message = "This license key was disabled by admin.",
                        shouldForceLock = true
                    )
                    ((keySnap.get("keyVersion") as? Number)?.toLong() ?: 1L) != storedKeyVersion ->
                        CloudLicenseCheckResult(
                            ok = false,
                            status = "KEY_CHANGED",
                            message = "Key rotated by admin. Enter the new key.",
                            shouldForceLock = true
                        )
                    run {
                        val maxD = (keySnap.get("maxDevices") as? Number)?.toInt() ?: 1
                        val singleBound = keySnap.getString("boundDeviceHash").orEmpty()
                        @Suppress("UNCHECKED_CAST")
                        val multiBound = (keySnap.get("boundDeviceHashes") as? List<String>).orEmpty()
                        if (maxD <= 1) singleBound != deviceHash
                        else singleBound != deviceHash && !multiBound.contains(deviceHash)
                    } ->
                        CloudLicenseCheckResult(
                            ok = false,
                            status = "REVOKED",
                            message = "Device was unbound by admin.",
                            shouldForceLock = true
                        )
                    ((keySnap.get("expiresAtMillis") as? Number)?.toLong() ?: 0L).let {
                        it > 0L && it <= System.currentTimeMillis()
                    } -> CloudLicenseCheckResult(
                        ok = false,
                        status = "EXPIRED",
                        message = "License expired. Contact admin.",
                        shouldForceLock = true
                    )
                    else -> CloudLicenseCheckResult(
                        ok = true,
                        status = "ACTIVE",
                        message = "Verified",
                        keyHash = storedKeyHash,
                        keyVersion = storedKeyVersion,
                        expiresAtMillis = (keySnap.get("expiresAtMillis") as? Number)?.toLong() ?: 0L,
                        latestVersion = cfg.latestVersion,
                        disabledFeatures = cfg.disabledFeatures
                    )
                }
            }.catch { error ->
                val fe = generateSequence(error) { it.cause }.filterIsInstance<FirebaseFirestoreException>().firstOrNull()
                if (fe == null && error is CancellationException) throw error
                if (auth.currentUser?.uid == uid) {
                    handleFirestoreError(fe ?: error, OperationType.GET, "devices/$deviceHash")
                    if (fe?.code == FirebaseFirestoreException.Code.PERMISSION_DENIED ||
                        fe?.code == FirebaseFirestoreException.Code.UNAUTHENTICATED
                    ) {
                        emit(
                            CloudLicenseCheckResult(
                                ok = false,
                                status = "REVOKED",
                                message = "Access denied by server.",
                                shouldForceLock = true
                            )
                        )
                    }
                }
            }
        )
    }

    suspend fun sendConsentHeartbeat(
        context: Context,
        consentGranted: Boolean,
        usbMode: String,
        rootDetected: Boolean
    ): Result<Unit> {
        if (!consentGranted) return Result.success(Unit)
        val deviceHash = RemoteLicenseClient.deviceHash(context)
        val path = "devices/$deviceHash"
        return try {
            requireUserId()
            db.collection("devices").document(deviceHash).update(
                mapOf(
                    "lastUsbMode" to usbMode.take(40),
                    "lastRootDetected" to rootDetected,
                    "appVersion" to BuildConfig.VERSION_NAME.take(24),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    // ==================== ADMIN OBSERVATION FLOWS ====================

    fun observeKeys(): Flow<List<CloudLicenseKey>> = flow {
        val uid = requireUserId()
        emitAll(
            db.collection("licenseKeys")
                .orderBy("createdAt", Query.Direction.DESCENDING)
                .snapshots()
                .map { snap -> snap.toObjects(CloudLicenseKey::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE) }
                .catch { error ->
                    val fe = generateSequence(error) { it.cause }.filterIsInstance<FirebaseFirestoreException>().firstOrNull()
                    if (fe == null && error is CancellationException) throw error
                    if (auth.currentUser?.uid == uid) handleFirestoreError(fe ?: error, OperationType.LIST, "licenseKeys")
                    throw error
                }
        )
    }

    fun observeDevices(): Flow<List<CloudBoundDevice>> = flow {
        val uid = requireUserId()
        emitAll(
            db.collection("devices")
                .orderBy("updatedAt", Query.Direction.DESCENDING)
                .snapshots()
                .map { snap -> snap.toObjects(CloudBoundDevice::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE) }
                .catch { error ->
                    val fe = generateSequence(error) { it.cause }.filterIsInstance<FirebaseFirestoreException>().firstOrNull()
                    if (fe == null && error is CancellationException) throw error
                    if (auth.currentUser?.uid == uid) handleFirestoreError(fe ?: error, OperationType.LIST, "devices")
                    throw error
                }
        )
    }

    fun observeConfig(): Flow<CloudAppConfig> = flow {
        val uid = requireUserId()
        emitAll(
            db.collection("appConfig").document("main")
                .snapshots()
                .map { snap ->
                    if (snap.exists()) {
                        snap.toObject(CloudAppConfig::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                            ?: CloudAppConfig()
                    } else CloudAppConfig()
                }
                .catch { error ->
                    val fe = generateSequence(error) { it.cause }.filterIsInstance<FirebaseFirestoreException>().firstOrNull()
                    if (fe == null && error is CancellationException) throw error
                    if (auth.currentUser?.uid == uid) handleFirestoreError(fe ?: error, OperationType.GET, "appConfig/main")
                    throw error
                }
        )
    }

    fun observeAuditLogs(): Flow<List<CloudAuditLog>> = flow {
        val uid = requireUserId()
        emitAll(
            db.collection("auditLogs")
                .orderBy("createdAt", Query.Direction.DESCENDING)
                .limit(100)
                .snapshots()
                .map { snap -> snap.toObjects(CloudAuditLog::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE) }
                .catch { error ->
                    val fe = generateSequence(error) { it.cause }.filterIsInstance<FirebaseFirestoreException>().firstOrNull()
                    if (fe == null && error is CancellationException) throw error
                    if (auth.currentUser?.uid == uid) handleFirestoreError(fe ?: error, OperationType.LIST, "auditLogs")
                    throw error
                }
        )
    }

    // ==================== ADMIN MUTATIONS ====================

    private fun writeAuditInBatch(
        batch: com.google.firebase.firestore.WriteBatch,
        action: String,
        target: String,
        detail: String
    ) {
        val user = auth.currentUser ?: return
        val logId = sanitizeId("log_${System.currentTimeMillis()}_${UUID.randomUUID().toString().take(8)}")
        batch.set(
            db.collection("auditLogs").document(logId),
            mapOf(
                "adminUid" to user.uid,
                "adminEmail" to user.email.orEmpty().take(128),
                "action" to action.take(48),
                "target" to target.take(128),
                "detail" to detail.take(240),
                "createdAt" to FieldValue.serverTimestamp()
            )
        )
    }

    suspend fun createLicenseKey(
        rawKey: String,
        label: String,
        maxDevices: Int,
        expiryDays: Int
    ): Result<Unit> {
        val clean = rawKey.trim()
        if (clean.length < 4) return Result.failure(IllegalArgumentException("Key must be at least 4 characters."))
        val keyHash = sha256Hex(clean)
        val keyId = sanitizeId("key_${UUID.randomUUID().toString().replace("-", "").take(16)}")
        val expiresAt = if (expiryDays > 0) System.currentTimeMillis() + expiryDays * 86_400_000L else 0L
        val safeLabel = label.trim().take(80)
        val hint = maskKeyHint(clean)
        val maxD = maxDevices.coerceIn(1, 500)

        return try {
            requireUserId()
            val batch = db.batch()
            batch.set(
                db.collection("licenseKeys").document(keyId),
                mapOf(
                    "keyHash" to keyHash,
                    "keyHint" to hint,
                    "label" to safeLabel,
                    "maxDevices" to maxD,
                    "active" to true,
                    "keyVersion" to 1,
                    "expiresAtMillis" to expiresAt,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            )
            batch.set(
                db.collection("keyLookups").document(keyHash),
                mapOf(
                    "keyId" to keyId,
                    "keyHint" to hint,
                    "label" to safeLabel,
                    "active" to true,
                    "maxDevices" to maxD,
                    "keyVersion" to 1,
                    "expiresAtMillis" to expiresAt,
                    "boundDeviceHash" to "",
                    "boundDeviceHashes" to emptyList<String>(),
                    "boundUserId" to "",
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            )
            writeAuditInBatch(batch, "KEY_CREATE", safeLabel.ifBlank { hint }, "maxDevices=$maxD, days=$expiryDays")
            batch.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, "licenseKeys/$keyId")
            Result.failure(e)
        }
    }

    suspend fun rotateLicenseKey(item: CloudLicenseKey, newRawKey: String): Result<Unit> {
        val clean = newRawKey.trim()
        if (clean.length < 4) return Result.failure(IllegalArgumentException("New key must be at least 4 characters."))
        val newHash = sha256Hex(clean)
        val nextVersion = item.keyVersion + 1L
        val newHint = maskKeyHint(clean)

        return try {
            requireUserId()
            val batch = db.batch()
            if (item.keyHash.length == 64 && item.keyHash != newHash) {
                batch.delete(db.collection("keyLookups").document(item.keyHash))
            }
            batch.set(
                db.collection("keyLookups").document(newHash),
                mapOf(
                    "keyId" to item.id,
                    "keyHint" to newHint,
                    "label" to item.label.take(80),
                    "active" to item.active,
                    "maxDevices" to item.maxDevices.toInt().coerceIn(1, 500),
                    "keyVersion" to nextVersion,
                    "expiresAtMillis" to item.expiresAtMillis,
                    "boundDeviceHash" to "",
                    "boundDeviceHashes" to emptyList<String>(),
                    "boundUserId" to "",
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            )
            batch.update(
                db.collection("licenseKeys").document(item.id),
                mapOf(
                    "keyHash" to newHash,
                    "keyHint" to newHint,
                    "keyVersion" to nextVersion,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            )
            writeAuditInBatch(batch, "KEY_ROTATE", item.label.ifBlank { item.id }, "Rotated to v$nextVersion")
            batch.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, "licenseKeys/${item.id}")
            Result.failure(e)
        }
    }

    suspend fun toggleKeyActive(item: CloudLicenseKey): Result<Unit> {
        val next = !item.active
        return try {
            requireUserId()
            val batch = db.batch()
            batch.update(
                db.collection("licenseKeys").document(item.id),
                mapOf("active" to next, "updatedAt" to FieldValue.serverTimestamp())
            )
            if (item.keyHash.length == 64) {
                batch.update(
                    db.collection("keyLookups").document(item.keyHash),
                    mapOf("active" to next, "updatedAt" to FieldValue.serverTimestamp())
                )
            }
            writeAuditInBatch(batch, if (next) "KEY_ENABLE" else "KEY_DISABLE", item.label.ifBlank { item.keyHint }, "active=$next")
            batch.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, "licenseKeys/${item.id}")
            Result.failure(e)
        }
    }

    suspend fun deleteLicenseKey(item: CloudLicenseKey): Result<Unit> {
        return try {
            requireUserId()
            val batch = db.batch()
            batch.delete(db.collection("licenseKeys").document(item.id))
            if (item.keyHash.length == 64) {
                batch.delete(db.collection("keyLookups").document(item.keyHash))
            }
            writeAuditInBatch(batch, "KEY_DELETE", item.label.ifBlank { item.keyHint }, "Deleted key")
            batch.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, "licenseKeys/${item.id}")
            Result.failure(e)
        }
    }

    suspend fun removeDevice(device: CloudBoundDevice): Result<Unit> {
        return try {
            requireUserId()
            val batch = db.batch()
            batch.update(
                db.collection("devices").document(device.id),
                mapOf(
                    "licenseKeyId" to "",
                    "keyHash" to "",
                    "status" to if (device.status == "BANNED") "BANNED" else "REVOKED",
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            )
            if (device.keyHash.length == 64) {
                val lookupRef = db.collection("keyLookups").document(device.keyHash)
                val lookupSnap = lookupRef.get().await()
                if (lookupSnap.exists()) {
                    val currentSingle = lookupSnap.getString("boundDeviceHash").orEmpty()
                    @Suppress("UNCHECKED_CAST")
                    val currentList = (lookupSnap.get("boundDeviceHashes") as? List<String>).orEmpty()
                    val updatedList = currentList.filterNot { it == device.id }
                    val needsUpdate = currentSingle == device.id || updatedList.size != currentList.size
                    if (needsUpdate) {
                        val nextSingle = if (currentSingle == device.id) updatedList.firstOrNull().orEmpty() else currentSingle
                        batch.update(
                            lookupRef,
                            mapOf(
                                "boundDeviceHash" to nextSingle,
                                "boundDeviceHashes" to updatedList,
                                "boundUserId" to if (nextSingle.isEmpty()) "" else lookupSnap.getString("boundUserId").orEmpty(),
                                "updatedAt" to FieldValue.serverTimestamp()
                            )
                        )
                    }
                }
            }
            writeAuditInBatch(batch, "DEVICE_REMOVE", device.shortDeviceId, "Unbound slot & revoked")
            batch.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, "devices/${device.id}")
            Result.failure(e)
        }
    }

    suspend fun setDeviceBanned(device: CloudBoundDevice, banned: Boolean): Result<Unit> {
        val nextStatus = if (banned) "BANNED" else "REVOKED"
        return try {
            requireUserId()
            val batch = db.batch()
            batch.update(
                db.collection("devices").document(device.id),
                mapOf(
                    "status" to nextStatus,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            )
            writeAuditInBatch(batch, if (banned) "DEVICE_BAN" else "DEVICE_UNBAN", device.shortDeviceId, "status=$nextStatus")
            batch.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, "devices/${device.id}")
            Result.failure(e)
        }
    }

    suspend fun saveAppConfig(
        maintenanceMode: Boolean,
        maintenanceMessage: String,
        latestVersion: String,
        disabledFeatures: List<String>,
        updateUrl: String = "",
        updateMessage: String = "",
        forceUpdate: Boolean = false,
        apkSha256: String = ""
    ): Result<Unit> {
        return try {
            requireUserId()
            val safeUrl = sanitizeHttpsUpdateUrl(updateUrl)
            val cleanSha = apkSha256.trim().lowercase().take(64)
            val batch = db.batch()
            batch.set(
                db.collection("appConfig").document("main"),
                mapOf(
                    "maintenanceMode" to maintenanceMode,
                    "maintenanceMessage" to maintenanceMessage.trim().take(200),
                    "latestVersion" to latestVersion.trim().take(24).ifBlank { "1.0" },
                    "updateUrl" to safeUrl,
                    "updateMessage" to updateMessage.trim().take(300),
                    "forceUpdate" to forceUpdate,
                    "apkSha256" to cleanSha,
                    "disabledFeatures" to disabledFeatures.take(20),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            )
            writeAuditInBatch(
                batch,
                "CONFIG_UPDATE",
                "appConfig/main",
                "v=${latestVersion.trim().take(16)}, force=$forceUpdate, maint=$maintenanceMode, disabled=${disabledFeatures.size}"
            )
            batch.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, "appConfig/main")
            Result.failure(e)
        }
    }
}
