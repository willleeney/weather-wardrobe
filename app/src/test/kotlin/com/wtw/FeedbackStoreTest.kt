package com.wtw

import androidx.test.core.app.ApplicationProvider
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import android.content.Context

@RunWith(RobolectricTestRunner::class)
class FeedbackStoreTest {

    private lateinit var store: FeedbackStore
    private lateinit var ctx: Context

    @Before
    fun setup() {
        ctx = ApplicationProvider.getApplicationContext()
        ctx.deleteDatabase("feedback.db")
        store = FeedbackStore(ctx)
    }

    @After
    fun teardown() {
        store.close()
    }

    private fun entry(
        tempMin: Double = 10.0, items: Set<String> = setOf("t-shirt", "heavy trousers")
    ) = FeedbackEntry(
        tempMin = tempMin, tempMax = 15.0,
        feelsMin = 8.0, feelsMax = 13.0,
        rainProb = 20, rainMm = 1.0,
        weatherCode = 61, windSpeed = 10.0,
        month = 5, items = items,
    )

    @Test
    fun `save and load`() {
        store.save(entry())
        val all = store.all()
        assertEquals(1, all.size)
        assertEquals(setOf("t-shirt", "heavy trousers"), all[0].items)
        assertEquals(10.0, all[0].tempMin, 0.01)
    }

    @Test
    fun `one per day replaces`() {
        store.save(entry(items = setOf("t-shirt")))
        assertEquals(1, store.count())

        store.save(entry(items = setOf("t-shirt", "warm jacket")))
        assertEquals(1, store.count())

        val all = store.all()
        assertEquals(setOf("t-shirt", "warm jacket"), all[0].items)
    }

    @Test
    fun `todayEntry returns todays save`() {
        store.save(entry(items = setOf("hoodie")))
        val today = store.todayEntry()
        assertNotNull(today)
        assertEquals(setOf("hoodie"), today!!.items)
    }

    @Test
    fun `todayEntry returns null when empty`() {
        assertNull(store.todayEntry())
    }

    @Test
    fun `count tracks entries`() {
        assertEquals(0, store.count())
        store.save(entry())
        assertEquals(1, store.count())
    }

    @Test
    fun `items stored as sorted csv`() {
        store.save(entry(items = setOf("z-item", "a-item", "m-item")))
        val all = store.all()
        assertEquals(setOf("a-item", "m-item", "z-item"), all[0].items)
    }
}
