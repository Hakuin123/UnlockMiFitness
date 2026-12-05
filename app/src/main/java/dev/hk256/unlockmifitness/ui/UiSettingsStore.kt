package dev.hk256.unlockmifitness.ui

import android.content.Context

/**
 * 模块界面自身的深色模式选项，持久化在本地 SharedPreferences 中，
 * 以便未连接 Xposed 框架时也能正常切换并记忆主题。
 */
enum class ThemeMode(val storageValue: Int, val label: String) {
    SYSTEM(0, "跟随系统"),
    LIGHT(1, "浅色"),
    DARK(2, "深色");

    companion object {
        fun fromStorage(value: Int): ThemeMode =
            entries.firstOrNull { it.storageValue == value } ?: SYSTEM
    }
}

data class LocalUiSettings(
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val monetEnabled: Boolean = false,
    val checkUpdateEnabled: Boolean = false,
    val experimentalPlaceholderEnabled: Boolean = false
)

object UiSettingsStore {
    private const val PREFS_NAME = "unlock_mi_fitness_ui_settings"
    private const val KEY_THEME_MODE = "theme_mode"
    private const val KEY_MONET_ENABLED = "monet_enabled"
    private const val KEY_CHECK_UPDATE = "check_update_enabled"
    private const val KEY_EXPERIMENTAL_PLACEHOLDER = "experimental_placeholder_enabled"

    fun load(context: Context): LocalUiSettings {
        val sp = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        return LocalUiSettings(
            themeMode = ThemeMode.fromStorage(sp.getInt(KEY_THEME_MODE, ThemeMode.SYSTEM.storageValue)),
            monetEnabled = sp.getBoolean(KEY_MONET_ENABLED, false),
            checkUpdateEnabled = sp.getBoolean(KEY_CHECK_UPDATE, false),
            experimentalPlaceholderEnabled = sp.getBoolean(KEY_EXPERIMENTAL_PLACEHOLDER, false)
        )
    }

    fun saveThemeMode(context: Context, mode: ThemeMode) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit().putInt(KEY_THEME_MODE, mode.storageValue).apply()
    }

    fun saveMonetEnabled(context: Context, enabled: Boolean) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit().putBoolean(KEY_MONET_ENABLED, enabled).apply()
    }

    fun saveCheckUpdateEnabled(context: Context, enabled: Boolean) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit().putBoolean(KEY_CHECK_UPDATE, enabled).apply()
    }

    fun saveExperimentalPlaceholder(context: Context, enabled: Boolean) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit().putBoolean(KEY_EXPERIMENTAL_PLACEHOLDER, enabled).apply()
    }
}
