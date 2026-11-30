package com.madeby.JAI

import android.content.SharedPreferences

fun SharedPreferences.safeInt(key: String, defValue: Int): Int {
    return try {
        getInt(key, defValue)
    } catch (_: ClassCastException) {
        try {
            (all[key] as? Number)?.toInt() ?: (all[key] as? String)?.toIntOrNull() ?: defValue
        } catch (_: Exception) {
            defValue
        }
    } catch (_: Exception) {
        defValue
    }
}

fun SharedPreferences.safeLong(key: String, defValue: Long): Long {
    return try {
        getLong(key, defValue)
    } catch (_: ClassCastException) {
        try {
            (all[key] as? Number)?.toLong() ?: (all[key] as? String)?.toLongOrNull() ?: defValue
        } catch (_: Exception) {
            defValue
        }
    } catch (_: Exception) {
        defValue
    }
}

fun SharedPreferences.safeBoolean(key: String, defValue: Boolean): Boolean {
    return try {
        getBoolean(key, defValue)
    } catch (_: ClassCastException) {
        try {
            when (val v = all[key]) {
                is Boolean -> v
                is String -> v.toBooleanStrictOrNull() ?: defValue
                is Number -> v.toLong() != 0L
                else -> defValue
            }
        } catch (_: Exception) {
            defValue
        }
    } catch (_: Exception) {
        defValue
    }
}

fun SharedPreferences.safeFloat(key: String, defValue: Float): Float {
    return try {
        getFloat(key, defValue)
    } catch (_: ClassCastException) {
        try {
            (all[key] as? Number)?.toFloat() ?: (all[key] as? String)?.toFloatOrNull() ?: defValue
        } catch (_: Exception) {
            defValue
        }
    } catch (_: Exception) {
        defValue
    }
}

fun SharedPreferences.safeString(key: String, defValue: String? = null): String? {
    return try {
        getString(key, defValue) ?: defValue
    } catch (_: ClassCastException) {
        try {
            all[key]?.toString() ?: defValue
        } catch (_: Exception) {
            defValue
        }
    } catch (_: Exception) {
        defValue
    }
}

