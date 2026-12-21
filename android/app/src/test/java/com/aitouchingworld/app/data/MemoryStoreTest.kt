package com.aitouchingworld.app.data

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class MemoryStoreTest {

    @get:Rule
    val tmp = TemporaryFolder()

    private fun option(ref: String, title: String, fallback: Boolean = false) =
        MemoryOption(ref = ref, title = title, subtitle = "sub", isFallback = fallback)

    private fun threeOptions(): List<MemoryOption> = listOf(
        option("app:alipay_metro", "支付宝乘车码"),
        option("app:meituan_home", "打开美团"),
        option("local:record_only", "只记下这一刻", fallback = true)
    )

    @Test
    fun persistsAcrossRestart() = runBlocking {
        val file = File(tmp.root, "memory.json")
        val store = MemoryStore(file)
        store.recordOffered(
            sessionId = "s1",
            sceneTitle = "地铁闸机前",
            sceneSummary = "你站在闸机前准备进站",
            sceneTags = listOf("闸机", "地铁"),
            timeBucket = "早上",
            locationLabel = "商圈名",
            networkType = "蜂窝网络",
            options = threeOptions(),
            createdAt = 1000L
        )
        val reopened = MemoryStore(file)
        val records = reopened.snapshot().records
        assertEquals(1, records.size)
        assertEquals("s1", records[0].id)
        assertEquals("地铁闸机前", records[0].sceneTitle)
        assertEquals("商圈名", records[0].locationLabel)
        assertEquals(3, records[0].options.size)
        assertNull(records[0].selectedRef)
    }

    @Test
    fun recordOfferedDeduplicatesBySessionId() = runBlocking {
        val file = File(tmp.root, "memory.json")
        val store = MemoryStore(file)
        val first = store.recordOffered("s1", "场景", "摘要", emptyList(), "中午", "家", "Wi-Fi", threeOptions())
        val second = store.recordOffered("s1", "场景2", "摘要2", emptyList(), "中午", "家", "Wi-Fi", threeOptions())
        assertTrue(first)
        assertFalse(second)
        assertEquals(1, store.snapshot().records.size)
        assertEquals("场景", store.snapshot().records[0].sceneTitle)
    }

    @Test
    fun selectionAndExecutionUpdateSameRecord() = runBlocking {
        val file = File(tmp.root, "memory.json")
        val store = MemoryStore(file)
        store.recordOffered("s1", "商场", "周末商场", emptyList(), "下午", "商场名", "Wi-Fi", threeOptions())
        assertTrue(store.recordSelection("s1", "app:meituan_home", "打开美团"))
        assertTrue(store.recordExecution("s1", "android_intent", true, "已打开「美团」"))

        val reopened = MemoryStore(file)
        val records = reopened.snapshot().records
        assertEquals(1, records.size)
        assertEquals("app:meituan_home", records[0].selectedRef)
        assertEquals("打开美团", records[0].selectedTitle)
        assertEquals("android_intent", records[0].execution?.kind)
        assertEquals(true, records[0].execution?.success)
        assertEquals("已打开「美团」", records[0].execution?.message)
    }

    @Test
    fun keepsAtMost200RecordsAndDropsOldest() = runBlocking {
        val file = File(tmp.root, "memory.json")
        val store = MemoryStore(file)
        for (i in 0 until 201) {
            store.recordOffered(
                sessionId = "s$i",
                sceneTitle = "场景$i",
                sceneSummary = "摘要",
                sceneTags = emptyList(),
                timeBucket = "晚上",
                locationLabel = "位置未知",
                networkType = "Wi-Fi",
                options = threeOptions(),
                createdAt = i.toLong()
            )
        }
        val records = store.snapshot().records
        assertEquals(200, records.size)
        assertEquals("s200", records.first().id)
        assertTrue(records.none { it.id == "s0" })
        assertEquals(200, MemoryStore(file).snapshot().records.size)
    }

    @Test
    fun clearDeletesFileAndState() = runBlocking {
        val file = File(tmp.root, "memory.json")
        val store = MemoryStore(file)
        store.recordOffered("s1", "场景", "摘要", emptyList(), "中午", "家", "Wi-Fi", threeOptions())
        assertTrue(file.exists())
        store.clear()
        assertFalse(file.exists())
        assertTrue(store.snapshot().records.isEmpty())
        assertTrue(MemoryStore(file).snapshot().records.isEmpty())
    }

    @Test
    fun corruptFileIsBackedUpAndTreatedAsEmpty() {
        val file = File(tmp.root, "memory.json")
        file.writeText("{ this is not valid json", Charsets.UTF_8)
        val store = MemoryStore(file)
        assertTrue(store.snapshot().records.isEmpty())
        assertTrue(File(tmp.root, "memory.corrupt.json").exists())
        assertNotNull(file.readText(Charsets.UTF_8))
    }

    @Test
    fun persistedFileHasNoCoordinatesOrMedia() = runBlocking {
        val file = File(tmp.root, "memory.json")
        val store = MemoryStore(file)
        store.recordOffered(
            sessionId = "s1",
            sceneTitle = "商圈",
            sceneSummary = "摘要",
            sceneTags = listOf("商场"),
            timeBucket = "下午",
            locationLabel = "商圈名",
            networkType = "Wi-Fi",
            options = threeOptions()
        )
        store.recordSelection("s1", "app:alipay_metro", "支付宝乘车码")
        store.recordExecution("s1", "android_intent", true, "已打开「支付宝 · 乘车码」")
        val text = file.readText(Charsets.UTF_8)
        assertTrue(text.contains("商圈名"))
        assertFalse(text.contains("latitude", ignoreCase = true))
        assertFalse(text.contains("longitude", ignoreCase = true))
        assertFalse(text.contains("31.2"))
        assertFalse(text.contains("121.4"))
        assertFalse(text.contains("base64", ignoreCase = true))
        assertFalse(text.contains("video", ignoreCase = true))
        assertFalse(text.contains("audio", ignoreCase = true))
    }
}
