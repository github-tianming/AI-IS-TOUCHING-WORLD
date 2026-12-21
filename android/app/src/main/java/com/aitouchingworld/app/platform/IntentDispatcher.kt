package com.aitouchingworld.app.platform

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import com.aitouchingworld.app.domain.CatalogEntry
import com.aitouchingworld.app.domain.KIND_ANDROID

class ActionExecutionException(message: String) : Exception(message)

data class LaunchOutcome(
    val success: Boolean,
    val message: String,
    val kind: String = KIND_ANDROID,
    val fallback: Boolean = false
)

class IntentDispatcher(context: Context) {
    private val appContext = context.applicationContext

    fun launch(entry: CatalogEntry): LaunchOutcome {
        val packageName = entry.packageName?.takeIf { it.isNotBlank() }
            ?: throw ActionExecutionException("该能力缺少目标应用")
        val pm = appContext.packageManager
        val uri = entry.uri?.takeIf { it.isNotBlank() }

        if (uri != null) {
            try {
                val intent = Intent(Intent.ACTION_VIEW, Uri.parse(uri))
                    .setPackage(packageName)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                if (intent.resolveActivity(pm) != null) {
                    appContext.startActivity(intent)
                    return LaunchOutcome(true, "已打开「${entry.title}」")
                }
            } catch (e: ActivityNotFoundException) {
                // Fall through to the app-launch fallback.
            } catch (e: SecurityException) {
                // Fall through to the app-launch fallback.
            } catch (e: Exception) {
                // Fall through to the app-launch fallback.
            }
        }

        val launchIntent = pm.getLaunchIntentForPackage(packageName)
            ?: throw ActionExecutionException("无法打开「${entry.title}」（应用未安装或已停用）")
        launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return try {
            appContext.startActivity(launchIntent)
            if (uri != null) {
                LaunchOutcome(true, "已打开「${entry.title}」（回退到应用主页）", fallback = true)
            } else {
                LaunchOutcome(true, "已打开「${entry.title}」")
            }
        } catch (e: Exception) {
            throw ActionExecutionException("无法启动「${entry.title}」：${e.message.orEmpty().take(80)}")
        }
    }
}
