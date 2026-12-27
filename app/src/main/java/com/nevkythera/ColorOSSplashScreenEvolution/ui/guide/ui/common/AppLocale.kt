package com.Nevkythera.ColorOSSplashScreenEvolution.ui.guide.ui.common

import android.content.Context
import android.content.ContextWrapper
import android.content.res.Configuration
import android.content.res.Resources
import android.os.LocaleList
import androidx.core.content.edit
import java.util.Locale
import com.Nevkythera.ColorOSSplashScreenEvolution.R

object AppLocale {
    const val LANGUAGE_SYSTEM = ""
    const val LANGUAGE_EN = "en"
    const val LANGUAGE_ZH_CN = "zh-CN"
    const val LANGUAGE_ZH_TW = "zh-TW"
    const val LANGUAGE_YUE = "yue-Hant"
    const val LANGUAGE_PSEUDO_HAN = "ja-Pseudo-CN"
    const val LANGUAGE_RU = "ru"
    const val LANGUAGE_VI = "vi"
    const val LANGUAGE_JA = "ja"
    const val LANGUAGE_KO = "ko"

    data class LanguageOption(val tag: String, val nativeName: String)

    // CSE 引导页只提供三种语言：跟随系统 / 简体中文 / English。
    val languages = listOf(
        LanguageOption(LANGUAGE_ZH_CN, "简体中文"),
        LanguageOption(LANGUAGE_EN, "English"),
    )

    fun options(context: Context): List<LanguageOption> =
        listOf(LanguageOption(LANGUAGE_SYSTEM, context.getString(R.string.language_system))) + languages

    fun displayName(context: Context, tag: String): String =
        options(context).firstOrNull { it.tag == tag.normalizeLanguageTag() }?.nativeName
            ?: context.getString(R.string.language_system)

    // The public identifier keeps the requested spelling; Android resource qualifiers require
    // the region before the variant. Keep the novelty locale separate from ordinary Japanese.
    fun resourceLanguageTag(languageTag: String): String =
        when (val tag = languageTag.normalizeLanguageTag()) {
            LANGUAGE_PSEUDO_HAN -> "ja-CN-pseudo"
            else -> tag
        }

    private const val PREFS_NAME = "onextbox_prefs"
    private const val KEY_APP_LANGUAGE = "app_language"

    fun getSelectedLanguageTag(context: Context): String {
        return context
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(KEY_APP_LANGUAGE, LANGUAGE_SYSTEM)
            .orEmpty()
            .normalizeLanguageTag()
            .takeIf { it in supportedLanguageTags }
            ?: LANGUAGE_SYSTEM
    }

    fun setSelectedLanguageTag(context: Context, languageTag: String) {
        val normalizedTag = languageTag
            .normalizeLanguageTag()
            .takeIf { it in supportedLanguageTags }
            ?: LANGUAGE_SYSTEM
        context
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit { putString(KEY_APP_LANGUAGE, normalizedTag) }
        // In-place UI localization must also update dates/numbers that use Locale.getDefault().
        val locale = if (normalizedTag.isBlank()) Resources.getSystem().configuration.locales[0]
            else Locale.forLanguageTag(resourceLanguageTag(normalizedTag))
        Locale.setDefault(locale)
    }

    fun wrapContext(context: Context): Context {
        return wrapContext(context, getSelectedLanguageTag(context))
    }

    fun wrapContext(context: Context, languageTag: String): Context {
        if (languageTag.isBlank()) return context

        val locale = Locale.forLanguageTag(resourceLanguageTag(languageTag))
        Locale.setDefault(locale)

        val configuration = Configuration(context.resources.configuration)
        configuration.setLocales(LocaleList(locale))
        val localized = context.createConfigurationContext(configuration)
        // createConfigurationContext 返回独立 ContextImpl，其 base 链不指向 Activity。
        // 直接作为 LocalContext 注入时，依赖从 Context 解析 Activity / Window 的 COUI
        // 宿主组件会拿不到 Activity（重入引导页且上次选过具体语言时必现）。
        // 包一层 ContextWrapper 并把 getBaseContext 指回原 Context，既保留本地化
        // Resources，又让 ContextCompat.findActivity() 沿 base 链找到 Activity。
        return object : ContextWrapper(localized) {
            override fun getBaseContext(): Context = context
        }
    }

    private val supportedLanguageTags = languages.mapTo(mutableSetOf(LANGUAGE_SYSTEM)) { it.tag }

    private fun String.normalizeLanguageTag(): String {
        return when (this) {
            "zh-HK", "zh-MO" -> LANGUAGE_ZH_TW
            "yue", "yue-HK" -> LANGUAGE_YUE
            "zh-CN-fakehan", "ja-CN-pseudo" -> LANGUAGE_PSEUDO_HAN
            else -> this
        }
    }
}
