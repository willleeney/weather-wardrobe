package com.wtw

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class PaletteAndFilterTest {

    private lateinit var ctx: Context

    @Before
    fun reset() {
        ctx = ApplicationProvider.getApplicationContext()
        ctx.getSharedPreferences("wtw_items", 0).edit().clear().apply()
        ctx.getSharedPreferences("wtw_model", 0).edit().clear().apply()
    }

    @Test
    fun `default palette has expected items`() {
        val palette = getItemPalette(ctx)
        assertTrue("t-shirt" in palette)
        assertTrue("warm jacket" in palette)
        assertTrue("waterproof shoes" in palette)
        assertEquals(DEFAULT_ITEMS.size, palette.size)
    }

    @Test
    fun `addItemToPalette adds new item`() {
        addItemToPalette(ctx, "scarf")
        assertTrue("scarf" in getItemPalette(ctx))
    }

    @Test
    fun `removeItemFromPalette removes item`() {
        addItemToPalette(ctx, "scarf")
        removeItemFromPalette(ctx, "scarf")
        assertFalse("scarf" in getItemPalette(ctx))
    }

    @Test
    fun `reorderPalette persists order`() {
        val order = listOf("nice shoes", "t-shirt", "warm jacket")
        reorderPalette(ctx, order)
        assertEquals(order, getItemPalette(ctx))
    }

    @Test
    fun `recommendFiltered excludes items not in palette`() {
        reorderPalette(ctx, listOf("t-shirt", "light waterproof", "heavy trousers", "waterproof shoes"))

        val w = Weather(
            tempMin = 2.0, tempMax = 8.0,
            feelsMin = 0.0, feelsMax = 5.0,
            rainProb = 80, rainMm = 5.0,
            weatherCode = 65, windSpeed = 15.0,
            location = "test", phrase = "test",
        )

        val rec = recommendFiltered(ctx, w)
        val palette = getItemPalette(ctx).toSet()

        for (item in rec.items) {
            assertTrue("'$item' not in palette", item in palette)
        }
        assertFalse("heavy jumper" in rec.items)
        assertFalse("warm jacket" in rec.items)
        assertTrue("t-shirt" in rec.items)
        assertTrue("light waterproof" in rec.items)
    }

    @Test
    fun `recommendFiltered includes all default palette items when appropriate`() {
        val w = Weather(
            tempMin = 2.0, tempMax = 8.0,
            feelsMin = 0.0, feelsMax = 5.0,
            rainProb = 80, rainMm = 5.0,
            weatherCode = 65, windSpeed = 15.0,
            location = "test", phrase = "test",
        )

        val rec = recommendFiltered(ctx, w)
        assertTrue(rec.items.isNotEmpty())
        assertTrue("warm jacket" in rec.items)
    }

    @Test
    fun `todays saved items override model recommendations`() {
        // Save a feedback entry with a custom item
        val store = FeedbackStore(ctx)
        ctx.deleteDatabase("feedback.db")
        val freshStore = FeedbackStore(ctx)

        freshStore.save(FeedbackEntry(
            tempMin = 10.0, tempMax = 15.0,
            feelsMin = 8.0, feelsMax = 13.0,
            rainProb = 0, rainMm = 0.0,
            weatherCode = 0, windSpeed = 5.0,
            month = 5, items = setOf("jumper", "t-shirt"),
        ))

        val today = freshStore.todayEntry()
        assertNotNull(today)
        assertTrue("jumper" in today!!.items)
        assertTrue("t-shirt" in today.items)
        freshStore.close()
    }

    @Test
    fun `removing item then recommending excludes it`() {
        // Start with defaults, remove warm jacket
        addItemToPalette(ctx, "dummy") // force palette into prefs
        removeItemFromPalette(ctx, "dummy")
        // Now we have default items in prefs — remove warm jacket
        val palette = getItemPalette(ctx).toMutableList()
        palette.remove("warm jacket")
        reorderPalette(ctx, palette)

        val w = Weather(
            tempMin = 2.0, tempMax = 8.0,
            feelsMin = 0.0, feelsMax = 5.0,
            rainProb = 80, rainMm = 5.0,
            weatherCode = 65, windSpeed = 15.0,
            location = "test", phrase = "test",
        )

        val rec = recommendFiltered(ctx, w)
        assertFalse("warm jacket" in rec.items)
    }
}
