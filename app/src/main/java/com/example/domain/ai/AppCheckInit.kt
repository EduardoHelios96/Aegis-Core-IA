package com.example.domain.ai

import android.content.Context
import android.content.Intent
import android.util.Log
import com.example.BuildConfig
import com.google.firebase.FirebaseApp
import com.google.firebase.appcheck.FirebaseAppCheck
import com.google.firebase.appcheck.debug.DebugAppCheckProviderFactory
import com.google.firebase.appcheck.recaptcha.RecaptchaAppCheckProviderFactory

private const val TAG = "AppCheckInit"

private const val DEBUG_TOKEN_EXTRA = "FIREBASE_APPCHECK_DEBUG_TOKEN"
private const val DEBUG_TOKEN_RES = "firebase_appcheck_debug_token"
private const val DEBUG_STORE_PREFIX = "com.google.firebase.appcheck.debug.store."
private const val DEBUG_SECRET_KEY = "com.google.firebase.appcheck.debug.DEBUG_SECRET"
private const val RECAPTCHA_SITE_KEY_RES = "recaptcha_site_key"

/**
 * Configures Firebase App Check safely across Debug (AI Studio / GitHub Actions) and Release builds.
 *
 * IMPORTANTE — ENERO 2027 (Exigencia de App Check en Firebase AI Logic):
 * Cuando Firebase vuelva a exigir App Check en AI Logic (enero 2027):
 * 1) En compilaciones DEBUG locales o de GitHub Actions:
 *    - Abre Firebase Console -> App Check -> Apps -> com.aistudio.aegiscore.vqtrnk -> "Manage debug tokens".
 *    - Crea/registra el debug token UUID generado por el dispositivo o uno fijo.
 *    - Pásalo mediante Intent extra `FIREBASE_APPCHECK_DEBUG_TOKEN`, o decláralo como recurso
 *      opcional `<string name="firebase_appcheck_debug_token">TU_UUID</string>` (sin subirlo a Git público).
 * 2) En compilaciones RELEASE:
 *    - Configura `<string name="recaptcha_site_key">TU_RECAPTCHA_ENTERPRISE_SITE_KEY</string>` en `strings.xml`.
 *
 * NOTA PARA APKs DEBUG DE GITHUB ACTIONS:
 * Instalar `DebugAppCheckProviderFactory` sin un debug token previamente registrado envía un token
 * aleatorio que Firebase rechaza con `"Firebase App Check token is invalid."` (HTTP 403).
 * Por eso en `BuildConfig.DEBUG` solo instalamos `DebugAppCheckProviderFactory` cuando existe un
 * token configurado (vía Intent extra, recurso opcional o SharedPreferences persistido).
 */
fun configureAppCheck(context: Context, intent: Intent?) {
    try {
        if (FirebaseApp.getApps(context).isEmpty()) {
            FirebaseApp.initializeApp(context)
        }

        val firebaseApp = FirebaseApp.getInstance()

        if (BuildConfig.DEBUG) {
            val persistenceKey = firebaseApp.persistenceKey
            val prefs = context.getSharedPreferences(
                "$DEBUG_STORE_PREFIX$persistenceKey",
                Context.MODE_PRIVATE
            )

            // 1) Intent extra injected by AI Studio / test harness
            val intentToken = intent?.getStringExtra(DEBUG_TOKEN_EXTRA)?.trim()
            // 2) Optional string resource for registered CI/developer debug builds
            val resTokenId = context.resources.getIdentifier(DEBUG_TOKEN_RES, "string", context.packageName)
            val resourceToken = if (resTokenId != 0) context.getString(resTokenId).trim() else ""

            // MainActivity es exportada: cualquier app podría mandar el
            // extra. Solo se acepta con formato UUID de debug token; un
            // valor arbitrario no se persiste en las preferencias de App Check.
            val uuidRegex = Regex(
                "^[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}$"
            )
            val resolvedToken = when {
                !intentToken.isNullOrEmpty() && uuidRegex.matches(intentToken) -> intentToken
                resourceToken.isNotEmpty() && uuidRegex.matches(resourceToken) -> resourceToken
                else -> ""
            }

            if (resolvedToken.isNotEmpty()) {
                // Must use commit() synchronously before DebugAppCheckProviderFactory reads it
                val saved = prefs.edit()
                    .putString(DEBUG_SECRET_KEY, resolvedToken)
                    .commit()
                if (!saved) {
                    Log.w(TAG, "No se pudo guardar el token debug de App Check.")
                }
                Log.d(TAG, "App Check debug secret guardado sincrónicamente (commit).")
            }

            val storedToken = prefs.getString(DEBUG_SECRET_KEY, null)?.trim()
            if (!storedToken.isNullOrEmpty()) {
                FirebaseAppCheck.getInstance().installAppCheckProviderFactory(
                    DebugAppCheckProviderFactory.getInstance()
                )
                Log.d(TAG, "DebugAppCheckProviderFactory instalado con token debug presente.")
            } else {
                // Avoid poisoning debug requests from externally-signed GitHub Actions APKs with an
                // unregistered random debug token while App Check is unenforced.
                Log.w(
                    TAG,
                    "DEBUG sin token App Check registrado: se omite DebugAppCheckProviderFactory para evitar HTTP 403 'token is invalid'. " +
                        "Para enero 2027, registra el debug token en Firebase Console (App Check -> Manage debug tokens) " +
                        "y pásalo por Intent extra '$DEBUG_TOKEN_EXTRA' o recurso '$DEBUG_TOKEN_RES'."
                )
            }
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
                    Log.d(TAG, "RecaptchaAppCheckProviderFactory instalado (Release).")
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
