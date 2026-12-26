package com.google.ai.edge.gallery.security

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.Build
import android.os.PersistableBundle
import android.util.Log
import java.io.File
import java.security.SecureRandom

/**
 * Box: Security utilities for privacy hardening.
 * Ported and extended from OfflineLLM SecurityUtils.
 */
object SecurityUtils {

    private const val TAG = "BoxSecurity"

    /**
     * Sanitize user input before sending to inference engine.
     * Removes null bytes, control characters, and enforces max length via Rust core.
     */
    fun sanitizePrompt(input: String, maxLength: Int = 4096): String {
        return com.box.gallery.core.BoxEngineBridge.sanitizePrompt(input, maxLength)
    }

    /**
     * Redact sensitive content for logging.
     * Never log full prompts or responses.
     */
    fun redactForLog(content: String): String {
        return com.box.gallery.core.BoxEngineBridge.redactForLog(content)
    }

    /**
     * Securely delete a file by overwriting with random bytes before deletion.
     * Three-pass overwrite: random, zeros, random (Rust core with Kotlin fallback).
     */
    fun secureDelete(file: File): Boolean {
        return com.box.gallery.core.BoxEngineBridge.secureWipeFile(file)
    }

    /**
     * Validate that a file path is within the allowed sandbox directory.
     * Prevents path traversal and sibling-prefix spoofing attacks via Rust core.
     */
    fun isPathSandboxed(path: String, sandboxDir: String): Boolean {
        return com.box.gallery.core.BoxEngineBridge.isPathSandboxed(path, sandboxDir)
    }

    /**
     * Copy text to clipboard with the isSensitive flag (API 33+).
     * Marks the clip as sensitive so it won't appear in clipboard preview.
     */
    fun copyToClipboardSensitive(context: Context, label: String, text: String) {
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        val clip = ClipData.newPlainText(label, text)
        clip.description.extras = PersistableBundle().apply {
            putBoolean("android.content.extra.IS_SENSITIVE", true)
        }
        clipboard.setPrimaryClip(clip)
    }

    /**
     * Generate a database encryption passphrase from Android Keystore.
     * If biometric DB encryption is enabled, the passphrase must be in PassphraseHolder
     * (set by MainActivity after biometric auth). Otherwise reads/generates from SharedPrefs.
     */
    fun getDatabasePassphrase(context: Context): ByteArray {
        if (BiometricEncryptionManager.isEnabled(context)) {
            return PassphraseHolder.get()
                ?: throw IllegalStateException("Database locked: biometric authentication required")
        }
        return getOrCreatePlainPassphrase(context)
    }

    fun getOrCreatePlainPassphrase(context: Context): ByteArray {
        val prefs = context.getSharedPreferences("box_security", Context.MODE_PRIVATE)
        val existing = prefs.getString("db_key", null)
        if (existing != null) {
            return android.util.Base64.decode(existing, android.util.Base64.NO_WRAP)
        }
        val passphrase = ByteArray(32)
        SecureRandom().nextBytes(passphrase)
        prefs.edit()
            .putString("db_key", android.util.Base64.encodeToString(passphrase, android.util.Base64.NO_WRAP))
            .apply()
        return passphrase
    }

    fun storePlainPassphrase(context: Context, passphrase: ByteArray) {
        context.getSharedPreferences("box_security", Context.MODE_PRIVATE).edit()
            .putString("db_key", android.util.Base64.encodeToString(passphrase, android.util.Base64.NO_WRAP))
            .apply()
    }

    fun clearPlainPassphrase(context: Context) {
        context.getSharedPreferences("box_security", Context.MODE_PRIVATE).edit()
            .remove("db_key")
            .apply()
    }
}
