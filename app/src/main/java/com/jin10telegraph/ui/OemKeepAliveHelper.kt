package com.jin10telegraph.ui

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.widget.Toast

object OemKeepAliveHelper {

    data class OemProfile(
        val brandLabel: String,
        val buttonLabel: String,
        val guideText: String
    )

    fun currentProfile(): OemProfile {
        val m = "${Build.MANUFACTURER} ${Build.BRAND}".lowercase()
        return when {
            m.contains("huawei") || m.contains("honor") -> OemProfile(
                brandLabel = "华为 / 荣耀",
                buttonLabel = "一键打开华为/荣耀应用启动管理",
                guideText = "建议：① 打开「应用启动管理」，关闭自动管理并全选允许自启动/关联启动/后台活动；② 多任务界面下拉 TickWire 卡片加锁。"
            )
            m.contains("xiaomi") || m.contains("redmi") || m.contains("poco") -> OemProfile(
                brandLabel = "小米 / 红米 (HyperOS / MIUI)",
                buttonLabel = "一键打开小米自启动与省电管理",
                guideText = "建议：① 开启「自启动」；② 省电策略设为「无限制」；③ 多任务界面长按 TickWire 卡片点击加锁。"
            )
            m.contains("oppo") || m.contains("realme") || m.contains("oneplus") -> OemProfile(
                brandLabel = "OPPO / 一加 / 真我 (ColorOS)",
                buttonLabel = "一键打开 ColorOS 后台与自启动管理",
                guideText = "建议：① 开启「允许自启动」与「允许完全后台行为」；② 多任务界面点击卡片右上角菜单锁定 TickWire。"
            )
            m.contains("vivo") || m.contains("iqoo") -> OemProfile(
                brandLabel = "vivo / iQOO (OriginOS)",
                buttonLabel = "一键打开 vivo 后台高耗电与自启动",
                guideText = "建议：① 电池中允许「后台高耗电」；② 权限管理中开启「自启动」；③ 多任务界面下拉锁定 TickWire。"
            )
            m.contains("samsung") -> OemProfile(
                brandLabel = "三星 (OneUI)",
                buttonLabel = "一键打开三星电池与后台限制设置",
                guideText = "建议：在「电池 → 后台使用限制」中将 TickWire 设为「不受限制」，并确认未放入休眠应用列表。"
            )
            else -> OemProfile(
                brandLabel = Build.MANUFACTURER.ifBlank { "安卓设备" },
                buttonLabel = "一键打开应用后台与自启动设置",
                guideText = "建议：在应用详情中将电池设为「无限制」，开启通知与锁屏横幅权限，避免息屏后后台轮询被系统回收。"
            )
        }
    }

    fun openAutoStartSettings(context: Context) {
        val m = "${Build.MANUFACTURER} ${Build.BRAND}".lowercase()
        val candidates = when {
            m.contains("huawei") || m.contains("honor") -> listOf(
                ComponentName("com.huawei.systemmanager", "com.huawei.systemmanager.startupmgr.ui.StartupNormalAppListActivity"),
                ComponentName("com.huawei.systemmanager", "com.huawei.systemmanager.appcontrol.activity.StartupAppControlActivity"),
                ComponentName("com.huawei.systemmanager", "com.huawei.systemmanager.optimize.process.ProtectActivity"),
                ComponentName("com.hihonor.systemmanager", "com.hihonor.systemmanager.startupmgr.ui.StartupNormalAppListActivity")
            )
            m.contains("xiaomi") || m.contains("redmi") || m.contains("poco") -> listOf(
                ComponentName("com.miui.securitycenter", "com.miui.permcenter.autostart.AutoStartManagementActivity"),
                ComponentName("com.miui.powerkeeper", "com.miui.powerkeeper.ui.HiddenAppsConfigActivity")
            )
            m.contains("oppo") || m.contains("realme") || m.contains("oneplus") -> listOf(
                ComponentName("com.coloros.safecenter", "com.coloros.safecenter.permission.startup.StartupAppListActivity"),
                ComponentName("com.oplus.safecenter", "com.oplus.safecenter.permission.startup.StartupAppListActivity"),
                ComponentName("com.coloros.safecenter", "com.coloros.safecenter.startupapp.StartupAppListActivity"),
                ComponentName("com.oppo.safe", "com.oppo.safe.permission.startup.StartupAppListActivity")
            )
            m.contains("vivo") || m.contains("iqoo") -> listOf(
                ComponentName("com.vivo.permissionmanager", "com.vivo.permissionmanager.activity.BgStartUpManagerActivity"),
                ComponentName("com.iqoo.secure", "com.iqoo.secure.ui.phoneoptimize.BgStartUpManager"),
                ComponentName("com.iqoo.secure", "com.iqoo.secure.ui.phoneoptimize.AddWhiteListActivity")
            )
            m.contains("samsung") -> listOf(
                ComponentName("com.samsung.android.lool", "com.samsung.android.sm.battery.ui.BatteryActivity"),
                ComponentName("com.samsung.android.sm", "com.samsung.android.sm.battery.ui.BatteryActivity")
            )
            m.contains("meizu") -> listOf(
                ComponentName("com.meizu.safe", "com.meizu.safe.permission.SmartBGActivity")
            )
            else -> emptyList()
        }

        for (cn in candidates) {
            try {
                val intent = Intent().apply {
                    component = cn
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                context.startActivity(intent)
                return
            } catch (_: Exception) {
            }
        }

        // 通用兜底：直达当前应用的系统详情页
        try {
            val appDetails = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                data = Uri.parse("package:${context.packageName}")
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(appDetails)
            Toast.makeText(context, "请在应用信息中将电池设为无限制并开启自启动", Toast.LENGTH_LONG).show()
        } catch (_: Exception) {
            Toast.makeText(context, "请手动打开系统设置 → 应用管理 → TickWire 开启后台权限", Toast.LENGTH_LONG).show()
        }
    }
}
