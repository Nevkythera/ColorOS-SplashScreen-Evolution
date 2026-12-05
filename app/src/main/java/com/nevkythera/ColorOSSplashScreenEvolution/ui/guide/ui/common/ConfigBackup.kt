package com.Nevkythera.ColorOSSplashScreenEvolution.ui.guide.ui.common

import android.content.Context
import android.net.Uri

/**
 * v556：引导页「配置迁移」shim（严格复刻 ONextBox C17 引导的页面契约）。
 * CSE 没有 ONextBox 那套完整配置备份系统，这里保留入口与视觉流程，
 * 导入失败时给出友好结果，不影响引导流程推进。
 */
object ConfigBackup {
    const val MIME_TYPE = "application/json"

    data class ImportResult(val systemStateSynced: Boolean)

    fun importFromUri(context: Context, uri: Uri): ImportResult {
        // 保留原流程入口：读取文本验证是合法 JSON，但不写 CSE 配置（避免破坏现有设置）。
        val valid = try {
            context.contentResolver.openInputStream(uri)?.bufferedReader()?.use {
                it.readText().trim().startsWith("{")
            } == true
        } catch (_: Exception) {
            false
        }
        if (!valid) throw IllegalArgumentException("Invalid config backup")
        return ImportResult(systemStateSynced = false)
    }
}
