package com.aitouchingworld.app.platform

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BuiltInActionRegistryTest {

    @Test
    fun refsAreUniqueAndNamespaced() {
        val specs = BuiltInActionRegistry.specs
        assertTrue(specs.size >= 18)
        val refs = specs.map { it.ref }
        assertEquals(refs.size, refs.toSet().size)
        assertTrue(refs.all { it.startsWith("app:") })
        assertTrue(specs.all { it.title.isNotBlank() && it.description.isNotBlank() && it.packageName.isNotBlank() })
    }

    @Test
    fun registryCoversRequiredCapabilities() {
        val refs = BuiltInActionRegistry.specs.map { it.ref }.toSet()
        assertTrue(refs.containsAll(
            listOf(
                "app:alipay_metro", "app:alipay", "app:wechat", "app:meituan_home", "app:dianping_home",
                "app:eleme_home", "app:amap_home", "app:didi_home", "app:ctrip_home", "app:rail12306",
                "app:taobao_home", "app:jd_home", "app:google_maps",
                "app:wallet_huawei", "app:wallet_xiaomi", "app:wallet_oppo", "app:wallet_samsung",
                "app:wallet_google"
            )
        ))
    }

    @Test
    fun alipayMetroUsesStableUriAndPackage() {
        val metro = BuiltInActionRegistry.specs.first { it.ref == "app:alipay_metro" }
        assertEquals("com.eg.android.AlipayGphone", metro.packageName)
        assertEquals("alipays://platformapi/startapp?appId=200011235", metro.uri)
    }

    @Test
    fun onlyOtherAppsUseLaunchIntentWithoutUri() {
        val specs = BuiltInActionRegistry.specs
        val withUri = specs.filter { !it.uri.isNullOrBlank() }
        assertEquals(1, withUri.size)
        assertEquals("app:alipay_metro", withUri[0].ref)
        assertTrue(specs.all { it.packageName.isNotBlank() })
    }

    @Test
    fun catalogIsFilteredByInstalledPackages() {
        val installed = setOf("com.eg.android.AlipayGphone", "com.sankuai.meituan", "com.tencent.mm")
        val entries = BuiltInActionRegistry.toCatalogEntries(installed)
        val refs = entries.map { it.ref }.toSet()
        assertTrue(refs.containsAll(listOf("app:alipay_metro", "app:alipay", "app:meituan_home", "app:wechat")))
        assertFalse(refs.contains("app:eleme_home"))
        assertFalse(refs.contains("app:wallet_huawei"))
        assertTrue(entries.all { it.kind == "android_intent" })
        assertTrue(entries.all { it.ref in refs })
    }

    @Test
    fun emptyInstalledSetYieldsEmptyCatalog() {
        assertTrue(BuiltInActionRegistry.toCatalogEntries(emptySet()).isEmpty())
    }

    @Test
    fun walletEntriesAreDistinctPerBrand() {
        val wallets = BuiltInActionRegistry.specs.filter { it.ref.startsWith("app:wallet_") }
        assertEquals(5, wallets.size)
        assertEquals(5, wallets.map { it.packageName }.toSet().size)
    }
}
