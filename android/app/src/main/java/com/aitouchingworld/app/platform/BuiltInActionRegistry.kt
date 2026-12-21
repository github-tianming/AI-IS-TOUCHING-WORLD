package com.aitouchingworld.app.platform

import com.aitouchingworld.app.domain.CatalogEntry
import com.aitouchingworld.app.domain.KIND_ANDROID

data class BuiltInActionSpec(
    val ref: String,
    val title: String,
    val description: String,
    val packageName: String,
    val uri: String? = null
)

/**
 * Android capabilities the model may choose. Only entries whose target package is installed are
 * exposed to the model. All launches stay inside this fixed registry: model output never supplies
 * a URI or package name directly.
 */
object BuiltInActionRegistry {
    val specs: List<BuiltInActionSpec> = listOf(
        BuiltInActionSpec(
            ref = "app:alipay_metro",
            title = "支付宝 · 乘车码",
            description = "打开支付宝乘车码页面，用于地铁或公交闸机前扫码通行，也可在卡包中使用已开通的交通卡。",
            packageName = "com.eg.android.AlipayGphone",
            uri = "alipays://platformapi/startapp?appId=200011235"
        ),
        BuiltInActionSpec(
            ref = "app:alipay",
            title = "支付宝",
            description = "打开支付宝首页，可继续使用付款码、卡包、出行与小程序。",
            packageName = "com.eg.android.AlipayGphone"
        ),
        BuiltInActionSpec(
            ref = "app:wallet_huawei",
            title = "华为钱包",
            description = "打开华为钱包，用于使用已绑定的 NFC 银行卡、交通卡或门禁卡。",
            packageName = "com.huawei.wallet"
        ),
        BuiltInActionSpec(
            ref = "app:wallet_xiaomi",
            title = "小米钱包",
            description = "打开小米钱包，用于使用已绑定的 NFC 银行卡、交通卡或门禁卡。",
            packageName = "com.miui.wallet"
        ),
        BuiltInActionSpec(
            ref = "app:wallet_oppo",
            title = "OPPO 钱包",
            description = "打开 OPPO 钱包，用于使用已绑定的 NFC 银行卡、交通卡或门禁卡。",
            packageName = "com.coloros.wallet"
        ),
        BuiltInActionSpec(
            ref = "app:wallet_samsung",
            title = "三星钱包",
            description = "打开三星钱包（Samsung Wallet），用于使用已绑定的 NFC 银行卡、交通卡或门禁卡。",
            packageName = "com.samsung.android.spay"
        ),
        BuiltInActionSpec(
            ref = "app:wallet_google",
            title = "Google 钱包",
            description = "打开 Google 钱包，用于使用已绑定的 NFC 银行卡、交通卡或票券。",
            packageName = "com.google.android.apps.walletnfcrel"
        ),
        BuiltInActionSpec(
            ref = "app:wechat",
            title = "微信",
            description = "打开微信，可继续使用扫一扫、乘车码、付款码或小程序。",
            packageName = "com.tencent.mm"
        ),
        BuiltInActionSpec(
            ref = "app:meituan_home",
            title = "美团",
            description = "打开美团，用于查看附近团购、到店套餐、外卖或买单优惠。",
            packageName = "com.sankuai.meituan"
        ),
        BuiltInActionSpec(
            ref = "app:dianping_home",
            title = "大众点评",
            description = "打开大众点评，用于查看附近餐厅、团购套餐、排队或评价。",
            packageName = "com.dianping.v1"
        ),
        BuiltInActionSpec(
            ref = "app:eleme_home",
            title = "饿了么",
            description = "打开饿了么，用于点外卖、买菜或查看附近餐饮优惠。",
            packageName = "me.ele"
        ),
        BuiltInActionSpec(
            ref = "app:amap_home",
            title = "高德地图",
            description = "打开高德地图，用于查看路线、导航、附近地点或打车。",
            packageName = "com.autonavi.minimap"
        ),
        BuiltInActionSpec(
            ref = "app:didi_home",
            title = "滴滴出行",
            description = "打开滴滴出行，用于快车、专车、拼车或出租车叫车。",
            packageName = "com.sdu.didi.psnger"
        ),
        BuiltInActionSpec(
            ref = "app:ctrip_home",
            title = "携程旅行",
            description = "打开携程旅行，用于酒店、机票、火车票或景点门票。",
            packageName = "ctrip.android.view"
        ),
        BuiltInActionSpec(
            ref = "app:rail12306",
            title = "铁路 12306",
            description = "打开铁路 12306，用于购买火车票、查看行程、候补或改签。",
            packageName = "com.MobileTicket"
        ),
        BuiltInActionSpec(
            ref = "app:taobao_home",
            title = "淘宝",
            description = "打开淘宝，用于搜索商品、比价或下单。",
            packageName = "com.taobao.taobao"
        ),
        BuiltInActionSpec(
            ref = "app:jd_home",
            title = "京东",
            description = "打开京东，用于搜索商品、比价或下单。",
            packageName = "com.jingdong.app.mall"
        ),
        BuiltInActionSpec(
            ref = "app:google_maps",
            title = "Google 地图",
            description = "打开 Google 地图，用于路线、导航或搜索附近地点。",
            packageName = "com.google.android.apps.maps"
        )
    )

    fun toCatalogEntries(installedPackages: Set<String>): List<CatalogEntry> =
        specs.filter { it.packageName in installedPackages }.map { spec ->
            CatalogEntry(
                ref = spec.ref,
                title = spec.title,
                description = spec.description,
                kind = KIND_ANDROID,
                packageName = spec.packageName,
                uri = spec.uri
            )
        }
}
