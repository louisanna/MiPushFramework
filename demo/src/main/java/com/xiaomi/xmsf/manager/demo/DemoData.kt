package com.xiaomi.xmsf.manager.demo

enum class DemoAppStatus { REGISTERED, UNREGISTERED, UNINSTALLED }

data class DemoAppItem(
    val name: String,
    val pkg: String,
    val status: DemoAppStatus,
    val lastPush: String? = null,
    val zygisk: Boolean = false,
)

data class DemoEventItem(
    val day: String,
    val time: String,
    val app: String,
    val pkg: String,
    val type: String,
    val summary: String,
    val result: String,
    val resultKind: Int, // 0 good, 1 warn, 2 bad
    val detail: String,
)

val DEMO_APPS = listOf(
    DemoAppItem("推送服务", "com.xiaomi.xmsf", DemoAppStatus.REGISTERED),
    DemoAppItem("米家", "com.xiaomi.smarthome", DemoAppStatus.REGISTERED, "最近推送：36 分钟前", zygisk = true),
    DemoAppItem("网易云音乐", "com.netease.cloudmusic", DemoAppStatus.REGISTERED, "最近推送：5 小时前", zygisk = true),
    DemoAppItem("哔哩哔哩HD", "tv.danmaku.bilibilihd", DemoAppStatus.REGISTERED, "最近推送：2 小时前"),
    DemoAppItem("QQ", "com.tencent.mobileqq", DemoAppStatus.REGISTERED, "最近推送：7 小时前"),
    DemoAppItem("酷安", "com.coolapk.market", DemoAppStatus.REGISTERED, "最近推送：昨天"),
    DemoAppItem("抖音", "com.ss.android.ugc.aweme", DemoAppStatus.REGISTERED, "最近推送：1 天前", zygisk = true),
    DemoAppItem("示例笔记", "com.example.notes", DemoAppStatus.UNREGISTERED, "未注册 · 未使用系统推送"),
    DemoAppItem("高德地图", "com.autonavi.minimap", DemoAppStatus.UNINSTALLED, "已卸载 · 不再显示其推送"),
)

val DEMO_EVENTS = listOf(
    DemoEventItem(
        day = "今天", time = "21:13", app = "米家", pkg = "com.xiaomi.smarthome",
        type = "设备消息", summary = "小米智能猫眼1S：有人经过",
        result = "已送达", resultKind = 0,
        detail = "{\n  \"app\": \"米家\",\n  \"package\": \"com.xiaomi.smarthome\",\n  \"type\": \"设备消息\",\n  \"title\": \"小米智能猫眼1S\",\n  \"summary\": \"21:13 有人经过\",\n  \"result\": \"已送达\"\n}"
    ),
    DemoEventItem(
        day = "今天", time = "20:41", app = "哔哩哔哩HD", pkg = "tv.danmaku.bilibilihd",
        type = "推送", summary = "追番更新：你关注的作品更新了",
        result = "已送达", resultKind = 0,
        detail = "{\n  \"app\": \"哔哩哔哩HD\",\n  \"package\": \"tv.danmaku.bilibilihd\",\n  \"type\": \"推送\",\n  \"title\": \"追番更新\",\n  \"result\": \"已送达\"\n}"
    ),
    DemoEventItem(
        day = "今天", time = "19:08", app = "网易云音乐", pkg = "com.netease.cloudmusic",
        type = "注册", summary = "MiPush 注册成功",
        result = "已注册", resultKind = 0,
        detail = "{\n  \"app\": \"网易云音乐\",\n  \"package\": \"com.netease.cloudmusic\",\n  \"type\": \"注册\",\n  \"result\": \"已注册\"\n}"
    ),
    DemoEventItem(
        day = "今天", time = "18:20", app = "QQ", pkg = "com.tencent.mobileqq",
        type = "推送", summary = "新消息提醒（已按应用设置拦截）",
        result = "已拦截", resultKind = 1,
        detail = "{\n  \"app\": \"QQ\",\n  \"package\": \"com.tencent.mobileqq\",\n  \"type\": \"推送\",\n  \"summary\": \"新消息提醒\",\n  \"result\": \"已拦截\"\n}"
    ),
    DemoEventItem(
        day = "昨天", time = "23:10", app = "米家", pkg = "com.xiaomi.smarthome",
        type = "设备消息", summary = "小米智能门锁 2：指静脉开锁",
        result = "已送达", resultKind = 0,
        detail = "{\n  \"app\": \"米家\",\n  \"package\": \"com.xiaomi.smarthome\",\n  \"type\": \"设备消息\",\n  \"summary\": \"指静脉开锁\",\n  \"result\": \"已送达\"\n}"
    ),
    DemoEventItem(
        day = "昨天", time = "17:02", app = "高德地图", pkg = "com.autonavi.minimap",
        type = "推送", summary = "应用已卸载，推送被丢弃",
        result = "已丢弃", resultKind = 2,
        detail = "{\n  \"app\": \"高德地图\",\n  \"package\": \"com.autonavi.minimap\",\n  \"type\": \"推送\",\n  \"result\": \"已丢弃\",\n  \"reason\": \"应用未安装\"\n}"
    ),
)

val DEMO_ZYGISK_DEFAULT = listOf(
    "com.ss.android.ugc.aweme",
    "com.netease.cloudmusic",
    "com.sankuai.meituan",
)
