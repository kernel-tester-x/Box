package com.box.gallery.ui.atomic

import android.content.Context

enum class KvCacheCompression(val id: String, val label: String, val badge: String) {
  TURBO3("turbo3", "Turbo3 (4.3×)", "Default"),
  Q8_0("q8_0", "Q8_0 (2×)", "Balanced"),
  F16("f16", "FP16 (1×)", "Full"),
  ;

  companion object {
    fun fromId(id: String?): KvCacheCompression =
      entries.firstOrNull { it.id.equals(id, ignoreCase = true) } ?: TURBO3
  }
}

object AtomicEnginePrefs {
  private const val PREFS = "box_atomic_engine"
  private const val KEY_KV_CACHE = "kv_cache_compression"

  fun getKvCacheCompression(context: Context): KvCacheCompression {
    val raw = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
      .getString(KEY_KV_CACHE, KvCacheCompression.TURBO3.id)
    return KvCacheCompression.fromId(raw)
  }

  fun setKvCacheCompression(context: Context, mode: KvCacheCompression) {
    context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
      .edit()
      .putString(KEY_KV_CACHE, mode.id)
      .apply()
  }
}
