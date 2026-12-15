package com.example.ai

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.util.Log
import com.example.BuildConfig
import com.google.firebase.FirebaseApp
import com.google.firebase.FirebaseOptions
import com.google.firebase.appcheck.FirebaseAppCheck
import com.google.firebase.appcheck.debug.DebugAppCheckProviderFactory
import com.google.firebase.appcheck.recaptcha.RecaptchaAppCheckProviderFactory
import org.json.JSONObject
import java.util.UUID

private const val TAG = "AppCheckInit"

private const val DEBUG_TOKEN_EXTRA = "FIREBASE_APPCHECK_DEBUG_TOKEN"
private const val DEBUG_STORE_PREFIX = "com.google.firebase.appcheck.debug.store."
private const val DEBUG_SECRET_KEY = "com.google.firebase.appcheck.debug.DEBUG_SECRET"
private const val RECAPTCHA_SITE_KEY_RES = "recaptcha_site_key"

private const val RUNTIME_PREFS = "pocket_pilot_firebase_runtime"
private const val KEY_PROJECT_ID = "project_id"
private const val KEY_APP_ID = "app_id"
private const val KEY_API_KEY = "api_key"
private const val KEY_SENDER_ID = "sender_id"
private const val KEY_STORAGE_BUCKET = "storage_bucket"
private const val KEY_WEB_CLIENT_ID = "web_client_id"

const val MISSING_FIREBASE_CONFIG_MESSAGE =
    "Firebase config (google-services.json) is missing from this APK build. Tap Configure Firebase below to paste app/google-services.json right now, or tap Use Offline Fallback to continue offline. (For GitHub Actions builds, add GOOGLE_SERVICES_JSON to Repository Secrets.)"

data class ParsedFirebaseConfig(
    val projectId: String,
    val applicationId: String,
    val apiKey: String,
    val gcmSenderId: String = "",
    val storageBucket: String = "",
    val defaultWebClientId: String = ""
)

fun isFirebaseInitialized(context: Context): Boolean {
    return runCatching { FirebaseApp.getApps(context).isNotEmpty() }.getOrDefault(false)
}

fun getRuntimeDefaultWebClientId(context: Context): String? {
    return context.getSharedPreferences(RUNTIME_PREFS, Context.MODE_PRIVATE)
        .getString(KEY_WEB_CLIENT_ID, null)
        ?.trim()
        ?.takeIf { it.isNotEmpty() }
}

fun parseGoogleServicesJson(rawJson: String, targetPackageName: String): Result<ParsedFirebaseConfig> {
    return runCatching {
        val root = JSONObject(rawJson.trim())
        val projectInfo = root.optJSONObject("project_info")
            ?: error("Missing 'project_info' object in google-services.json.")
        val projectId = projectInfo.optString("project_id").trim()
        val senderId = projectInfo.optString("project_number").trim()
        val storageBucket = projectInfo.optString("storage_bucket").trim()

        val clients = root.optJSONArray("client")
            ?: error("Missing 'client' array in google-services.json.")
        if (clients.length() == 0) {
            error("No client entries found in google-services.json.")
        }

        var matchedClient = clients.getJSONObject(0)
        for (i in 0 until clients.length()) {
            val candidate = clients.optJSONObject(i) ?: continue
            val pkg = candidate.optJSONObject("client_info")
                ?.optJSONObject("android_client_info")
                ?.optString("package_name")
                ?.trim()
            if (pkg == targetPackageName) {
                matchedClient = candidate
                break
            }
        }

        val appId = matchedClient.optJSONObject("client_info")
            ?.optString("mobilesdk_app_id")
            ?.trim()
            .orEmpty()
        val apiKey = matchedClient.optJSONArray("api_key")
            ?.optJSONObject(0)
            ?.optString("current_key")
            ?.trim()
            .orEmpty()

        var webClientId = ""
        val oauthClients = matchedClient.optJSONArray("oauth_client")
        if (oauthClients != null) {
            for (i in 0 until oauthClients.length()) {
                val entry = oauthClients.optJSONObject(i) ?: continue
                if (entry.optInt("client_type") == 3) {
                    webClientId = entry.optString("client_id").trim()
                    if (webClientId.isNotEmpty()) break
                }
            }
        }

        if (projectId.isEmpty() || appId.isEmpty() || apiKey.isEmpty()) {
            error("google-services.json is missing project_id, mobilesdk_app_id, or current_key.")
        }

        ParsedFirebaseConfig(
            projectId = projectId,
            applicationId = appId,
            apiKey = apiKey,
            gcmSenderId = senderId,
            storageBucket = storageBucket,
            defaultWebClientId = webClientId
        )
    }
}

fun saveAndInitializeFirebaseFromJson(context: Context, rawJson: String): Result<Unit> {
    val parsed = parseGoogleServicesJson(rawJson, context.packageName).getOrElse {
        return Result.failure(it)
    }
    return saveAndInitializeFirebaseManual(
        context = context,
        projectId = parsed.projectId,
        appId = parsed.applicationId,
        apiKey = parsed.apiKey,
        senderId = parsed.gcmSenderId,
        storageBucket = parsed.storageBucket,
        defaultWebClientId = parsed.defaultWebClientId
    )
}

fun saveAndInitializeFirebaseManual(
    context: Context,
    projectId: String,
    appId: String,
    apiKey: String,
    senderId: String = "",
    storageBucket: String = "",
    defaultWebClientId: String = ""
): Result<Unit> {
    val cleanProject = projectId.trim()
    val cleanAppId = appId.trim()
    val cleanKey = apiKey.trim()
    if (cleanProject.isEmpty() || cleanAppId.isEmpty() || cleanKey.isEmpty()) {
        return Result.failure(IllegalArgumentException("Project ID, Mobile SDK App ID, and API Key are all required."))
    }

    context.getSharedPreferences(RUNTIME_PREFS, Context.MODE_PRIVATE)
        .edit()
        .putString(KEY_PROJECT_ID, cleanProject)
        .putString(KEY_APP_ID, cleanAppId)
        .putString(KEY_API_KEY, cleanKey)
        .putString(KEY_SENDER_ID, senderId.trim())
        .putString(KEY_STORAGE_BUCKET, storageBucket.trim())
        .putString(KEY_WEB_CLIENT_ID, defaultWebClientId.trim())
        .commit()

    return if (ensureFirebaseInitialized(context)) {
        Result.success(Unit)
    } else {
        Result.failure(IllegalStateException("Could not initialize FirebaseApp with the provided values."))
    }
}

fun ensureFirebaseInitialized(
    context: Context,
    intent: Intent? = null,
    installAppCheck: Boolean = true
): Boolean {
    if (isFirebaseInitialized(context)) {
        return true
    }

    val defaultApp = runCatching { FirebaseApp.initializeApp(context) }.getOrNull()
    if (defaultApp != null) {
        if (installAppCheck) installAppCheckProvider(context, intent)
        return true
    }

    val prefs = context.getSharedPreferences(RUNTIME_PREFS, Context.MODE_PRIVATE)
    val savedProject = prefs.getString(KEY_PROJECT_ID, "").orEmpty().trim()
    val savedAppId = prefs.getString(KEY_APP_ID, "").orEmpty().trim()
    val savedKey = prefs.getString(KEY_API_KEY, "").orEmpty().trim()
    if (savedProject.isNotEmpty() && savedAppId.isNotEmpty() && savedKey.isNotEmpty()) {
        val options = FirebaseOptions.Builder()
            .setProjectId(savedProject)
            .setApplicationId(savedAppId)
            .setApiKey(savedKey)
            .apply {
                val sender = prefs.getString(KEY_SENDER_ID, "").orEmpty().trim()
                if (sender.isNotEmpty()) setGcmSenderId(sender)
                val bucket = prefs.getString(KEY_STORAGE_BUCKET, "").orEmpty().trim()
                if (bucket.isNotEmpty()) setStorageBucket(bucket)
            }
            .build()
        val initialized = runCatching {
            FirebaseApp.initializeApp(context, options)
            true
        }.getOrDefault(false)
        if (initialized) {
            if (installAppCheck) installAppCheckProvider(context, intent)
            return true
        }
    }

    Log.e(
        TAG,
        "Default FirebaseApp could not be initialized: google-services.json resources and runtime config are absent."
    )
    return false
}

fun configureAppCheck(context: Context, intent: Intent?): Boolean {
    val initialized = ensureFirebaseInitialized(context, intent, installAppCheck = false)
    if (!initialized) return false
    installAppCheckProvider(context, intent)
    return true
}

fun getFirebaseProjectId(context: Context): String? {
    if (!isFirebaseInitialized(context)) return null
    return runCatching { FirebaseApp.getInstance().options.projectId }
        .getOrNull()
        ?.trim()
        ?.takeIf { it.isNotEmpty() }
}

fun getAppCheckDebugToken(context: Context): String? {
    if (!BuildConfig.DEBUG || !isFirebaseInitialized(context)) return null
    return runCatching {
        val persistenceKey = FirebaseApp.getInstance().persistenceKey
        val prefs = context.getSharedPreferences(
            "$DEBUG_STORE_PREFIX$persistenceKey",
            Context.MODE_PRIVATE
        )
        prefs.getString(DEBUG_SECRET_KEY, null)?.trim()?.takeIf { it.isNotEmpty() }
    }.getOrNull()
}

fun saveAppCheckDebugToken(context: Context, rawToken: String): Result<Unit> {
    if (!BuildConfig.DEBUG) {
        return Result.failure(IllegalStateException("App Check debug tokens only apply to debug builds."))
    }
    val cleanToken = rawToken.trim()
    if (cleanToken.isEmpty() || cleanToken.length < 8) {
        return Result.failure(IllegalArgumentException("Enter a valid Firebase App Check debug token UUID."))
    }
    if (!ensureFirebaseInitialized(context, installAppCheck = false)) {
        return Result.failure(IllegalStateException("Firebase is not initialized yet. Configure google-services.json first."))
    }
    return runCatching {
        val persistenceKey = FirebaseApp.getInstance().persistenceKey
        val prefs = context.getSharedPreferences(
            "$DEBUG_STORE_PREFIX$persistenceKey",
            Context.MODE_PRIVATE
        )
        prefs.edit()
            .putString(DEBUG_SECRET_KEY, cleanToken)
            .commit()
        FirebaseAppCheck.getInstance().installAppCheckProviderFactory(
            DebugAppCheckProviderFactory.getInstance()
        )
    }
}

@SuppressLint("DiscouragedApi")
private fun installAppCheckProvider(context: Context, intent: Intent?) {
    try {
        if (!isFirebaseInitialized(context)) return

        if (BuildConfig.DEBUG) {
            val debugToken = intent?.getStringExtra(DEBUG_TOKEN_EXTRA)
            val persistenceKey = FirebaseApp.getInstance().persistenceKey
            val prefs = context.getSharedPreferences(
                "$DEBUG_STORE_PREFIX$persistenceKey",
                Context.MODE_PRIVATE
            )

            if (!debugToken.isNullOrEmpty()) {
                // Synchronous commit() is required before DebugAppCheckProviderFactory reads it.
                prefs.edit()
                    .putString(DEBUG_SECRET_KEY, debugToken)
                    .commit()
                Log.d(TAG, "App Check debug secret configured successfully.")
            } else {
                val existing = prefs.getString(DEBUG_SECRET_KEY, null)?.trim().orEmpty()
                if (existing.isEmpty()) {
                    prefs.edit()
                        .putString(DEBUG_SECRET_KEY, UUID.randomUUID().toString())
                        .commit()
                }
                Log.w(TAG, "No debug token found in Intent extra; using persisted App Check debug secret.")
            }

            FirebaseAppCheck.getInstance().installAppCheckProviderFactory(
                DebugAppCheckProviderFactory.getInstance()
            )
            Log.d(TAG, "DebugAppCheckProviderFactory installed.")
        } else {
            val resId = context.resources.getIdentifier(
                RECAPTCHA_SITE_KEY_RES,
                "string",
                context.packageName
            )
            if (resId != 0) {
                val siteKey = context.getString(resId)
                if (siteKey.isNotBlank()) {
                    FirebaseAppCheck.getInstance().installAppCheckProviderFactory(
                        RecaptchaAppCheckProviderFactory.getInstance(siteKey)
                    )
                    Log.d(TAG, "RecaptchaAppCheckProviderFactory installed.")
                } else {
                    Log.e(TAG, "recaptcha_site_key resource string is blank.")
                }
            } else {
                Log.e(TAG, "recaptcha_site_key string resource not found in package.")
            }
        }
    } catch (e: Exception) {
        Log.e(TAG, "Failed to initialize Firebase App Check", e)
    }
}
