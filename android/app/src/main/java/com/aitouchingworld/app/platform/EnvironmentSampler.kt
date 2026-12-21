package com.aitouchingworld.app.platform

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.BatteryManager
import com.aitouchingworld.app.domain.EnvironmentComposer
import com.aitouchingworld.app.domain.EnvironmentInfo
import java.time.ZoneId

class EnvironmentSampler(context: Context) {
    private val appContext = context.applicationContext

    fun collect(nowMs: Long = System.currentTimeMillis()): EnvironmentInfo {
        val zone = ZoneId.systemDefault()
        val battery = readBattery()
        val network = readNetwork()
        return EnvironmentComposer.compose(
            nowMs = nowMs,
            zone = zone,
            batteryPercent = battery.first,
            charging = battery.second,
            networkType = network.first,
            isWifi = network.second
        )
    }

    private fun readBattery(): Pair<Int?, Boolean?> {
        return try {
            val manager = appContext.getSystemService(Context.BATTERY_SERVICE) as? BatteryManager
            if (manager == null) {
                null to null
            } else {
                val percent = runCatching {
                    manager.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)
                }.getOrNull()?.takeIf { it in 0..100 }
                val charging = runCatching { manager.isCharging }.getOrNull()
                percent to charging
            }
        } catch (e: Exception) {
            null to null
        }
    }

    private fun readNetwork(): Pair<String, Boolean> {
        return try {
            val manager = appContext.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
                ?: return "未知" to false
            val network = manager.activeNetwork ?: return "离线" to false
            val capabilities = manager.getNetworkCapabilities(network) ?: return "未知" to false
            when {
                capabilities.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> "Wi-Fi" to true
                capabilities.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> "蜂窝网络" to false
                capabilities.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> "以太网" to false
                capabilities.hasTransport(NetworkCapabilities.TRANSPORT_VPN) -> "VPN" to false
                else -> "其他网络" to false
            }
        } catch (e: SecurityException) {
            "未知" to false
        } catch (e: Exception) {
            "未知" to false
        }
    }
}
