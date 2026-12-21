package com.aitouchingworld.app.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class LocationLabelTest {

    @Test
    fun joinsAvailablePartsInOrder() {
        val label = LocationLabel.format(
            country = "中国",
            adminArea = "上海市",
            locality = "上海市",
            subLocality = "浦东新区",
            thoroughfare = "陆家嘴环路",
            featureName = null
        )
        assertEquals("中国 上海市 浦东新区 陆家嘴环路", label)
    }

    @Test
    fun skipsBlankAndDuplicateParts() {
        val label = LocationLabel.format(
            country = null,
            adminArea = "  ",
            locality = "北京市",
            subLocality = "朝阳区",
            thoroughfare = "北京市",
            featureName = "三里屯"
        )
        assertEquals("北京市 朝阳区 三里屯", label)
    }

    @Test
    fun allBlankReturnsNull() {
        assertNull(LocationLabel.format(null, null, " ", null, null, null))
    }
}
