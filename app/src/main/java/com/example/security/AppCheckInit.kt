package com.example.security

import android.content.Context
import android.content.Intent
import android.util.Log
import com.example.BuildConfig
import com.google.firebase.FirebaseApp
import com.google.firebase.appcheck.FirebaseAppCheck
import com.google.firebase.appcheck.debug.DebugAppCheckProviderFactory
import com.google.firebase.appcheck.recaptcha.RecaptchaAppCheckProviderFactory
import java.util.UUID

private const val TAG = "AppCheckInit"

private const val DEBUG_TOKEN_EXTRA = "FIREBASE_APPCHECK_DEBUG_TOKEN"
private const val DEBUG_STORE_PREFIX = "com.google.firebase.appcheck.debug.store."
private const val DEBUG_SECRET_KEY = "com.google.firebase.appcheck.debug.DEBUG_SECRET"
private const val HARNESS_TOKEN_FLAG = "rootx_harness_debug_token_injected"
private const val FORCE_DEBUG_MODE_KEY = "rootx_force_debug_appcheck_mode"
private const val RECAPTCHA_SITE_KEY_RES = "recaptcha_site_key"

@Volatile
private var activeAppCheckMode: String = "Not Initialized"

fun activeAppCheckModeLabel(): String = activeAppCheckMode

private fun appCheckDebugPrefs(context: Context) = run {
    if (FirebaseApp.getApps(context).isEmpty()) {
        FirebaseApp.initializeApp(context)
    }
    val persistenceKey = FirebaseApp.getInstance().persistenceKey
    context.getSharedPreferences(
        "$DEBUG_STORE_PREFIX$persistenceKey",
        Context.MODE_PRIVATE
    )
}

/**
 * Returns whether the user explicitly switched this sideloaded Debug APK
 * to Debug Token attestation mode (for devices rejected by reCAPTCHA Enterprise).
 */
fun isForceDebugAppCheckEnabled(context: Context): Boolean {
    if (!BuildConfig.DEBUG) return false
    return runCatching {
        appCheckDebugPrefs(context).getBoolean(FORCE_DEBUG_MODE_KEY, false)
    }.getOrDefault(false)
}

/**
 * Persists a debug-only preference switching between reCAPTCHA Enterprise and
 * DebugAppCheckProviderFactory on next app launch. Never takes effect in Release builds.
 */
fun setForceDebugAppCheckEnabled(context: Context, enabled: Boolean) {
    if (!BuildConfig.DEBUG) return
    runCatching {
        appCheckDebugPrefs(context).edit()
            .putBoolean(FORCE_DEBUG_MODE_KEY, enabled)
            .commit()
    }
}

/**
 * Reads or creates the local App Check Debug Token UUID stored in Firebase's own
 * SharedPreferences so a developer/tester on a real phone can register it in
 * Firebase Console > App Check > Apps > Manage debug tokens without needing Logcat.
 * Returns empty string on Release builds.
 */
fun getOrCreateLocalDebugToken(context: Context): String {
    if (!BuildConfig.DEBUG) return ""
    return runCatching {
        val prefs = appCheckDebugPrefs(context)
        val existing = prefs.getString(DEBUG_SECRET_KEY, null)
        if (!existing.isNullOrBlank()) {
            existing
        } else {
            val generated = UUID.randomUUID().toString()
            prefs.edit()
                .putString(DEBUG_SECRET_KEY, generated)
                .commit()
            generated
        }
    }.getOrDefault("")
}

/**
 * Configures Firebase App Check before any UI rendering, ViewModel creation, or Firebase call.
 * Must be invoked from MainActivity.onCreate() with the launch Intent so debug tokens are
 * persisted synchronously via commit() before DebugAppCheckProviderFactory initializes.
 */
fun configureAppCheck(context: Context, intent: Intent?) {
    try {
        if (FirebaseApp.getApps(context).isEmpty()) {
            FirebaseApp.initializeApp(context)
        }

        if (BuildConfig.DEBUG) {
            val prefs = appCheckDebugPrefs(context)
            val debugToken = intent?.getStringExtra(DEBUG_TOKEN_EXTRA)
            val hasHarnessToken = prefs.getBoolean(HARNESS_TOKEN_FLAG, false) &&
                !prefs.getString(DEBUG_SECRET_KEY, null).isNullOrEmpty()
            val forceDebugMode = prefs.getBoolean(FORCE_DEBUG_MODE_KEY, false)

            if (!debugToken.isNullOrEmpty()) {
                // Synchronous commit() avoids a race condition with DebugAppCheckProviderFactory.
                prefs.edit()
                    .putString(DEBUG_SECRET_KEY, debugToken)
                    .putBoolean(HARNESS_TOKEN_FLAG, true)
                    .commit()
                Log.d(TAG, "App Check debug secret configured successfully.")
                FirebaseAppCheck.getInstance().installAppCheckProviderFactory(
                    DebugAppCheckProviderFactory.getInstance()
                )
                activeAppCheckMode = "Debug Token (harness)"
                Log.d(TAG, "DebugAppCheckProviderFactory installed.")
            } else if (hasHarnessToken) {
                Log.d(TAG, "Using persisted harness App Check debug secret.")
                FirebaseAppCheck.getInstance().installAppCheckProviderFactory(
                    DebugAppCheckProviderFactory.getInstance()
                )
                activeAppCheckMode = "Debug Token (persisted)"
            } else if (forceDebugMode) {
                // Ensures a stable UUID exists before DebugAppCheckProviderFactory initializes.
                getOrCreateLocalDebugToken(context)
                FirebaseAppCheck.getInstance().installAppCheckProviderFactory(
                    DebugAppCheckProviderFactory.getInstance()
                )
                activeAppCheckMode = "Debug Token (manual)"
                Log.d(TAG, "Manual DebugAppCheckProviderFactory installed.")
            } else {
                // Sideloaded Debug APK launched without harness Intent extra:
                // use provisioned reCAPTCHA Enterprise by default.
                val recaptchaInstalled = installRecaptchaProvider(context)
                if (recaptchaInstalled) {
                    activeAppCheckMode = "reCAPTCHA Enterprise"
                } else {
                    Log.w(TAG, "No debug token or reCAPTCHA key available; using DebugAppCheckProviderFactory.")
                    getOrCreateLocalDebugToken(context)
                    FirebaseAppCheck.getInstance().installAppCheckProviderFactory(
                        DebugAppCheckProviderFactory.getInstance()
                    )
                    activeAppCheckMode = "Debug (unregistered)"
                }
            }
        } else {
            val installed = installRecaptchaProvider(context)
            activeAppCheckMode = if (installed) "reCAPTCHA Enterprise" else "Missing reCAPTCHA key"
        }
    } catch (e: Exception) {
        activeAppCheckMode = "Init Failed (${e.javaClass.simpleName})"
        Log.e(TAG, "Failed to initialize Firebase App Check", e)
    }
}

private fun installRecaptchaProvider(context: Context): Boolean {
    return try {
        val resId = context.resources.getIdentifier(
            RECAPTCHA_SITE_KEY_RES,
            "string",
            context.packageName
        )
        if (resId == 0) {
            Log.e(TAG, "recaptcha_site_key string resource not found in package.")
            return false
        }
        val siteKey = context.getString(resId)
        if (siteKey.isBlank()) {
            Log.e(TAG, "recaptcha_site_key resource string is blank.")
            return false
        }
        FirebaseAppCheck.getInstance().installAppCheckProviderFactory(
            RecaptchaAppCheckProviderFactory.getInstance(siteKey)
        )
        Log.d(TAG, "RecaptchaAppCheckProviderFactory installed.")
        true
    } catch (e: Exception) {
        Log.e(TAG, "Failed to install RecaptchaAppCheckProviderFactory", e)
        false
    }
}
