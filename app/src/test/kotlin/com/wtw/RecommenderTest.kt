package com.wtw

import org.junit.Assert.*
import org.junit.Test

class RecommenderTest {

    // ── Rule-based recommend() ──

    @Test
    fun `cold wet weather suggests warm jacket and waterproof`() {
        val w = weather(feelsMin = 3.0, feelsMax = 6.0, rainProb = 60, weatherCode = 61)
        val rec = recommend(w)
        assertTrue("t-shirt" in rec.items)
        assertTrue("heavy jumper" in rec.items)
        assertTrue("warm jacket" in rec.items)
        assertTrue("light waterproof" in rec.items)
        assertTrue("heavy trousers" in rec.items)
        assertTrue("waterproof shoes" in rec.items)
        assertTrue(rec.isWet)
    }

    @Test
    fun `warm dry weather is minimal`() {
        val w = weather(feelsMin = 18.0, feelsMax = 22.0, rainProb = 5, weatherCode = 0)
        val rec = recommend(w)
        assertTrue("t-shirt" in rec.items)
        assertTrue("light trousers" in rec.items)
        assertTrue("nice shoes" in rec.items)
        assertFalse("heavy jumper" in rec.items)
        assertFalse("warm jacket" in rec.items)
        assertFalse("light waterproof" in rec.items)
        assertFalse(rec.isWet)
    }

    @Test
    fun `mild weather suggests light jumper`() {
        val w = weather(feelsMin = 13.0, feelsMax = 16.0, rainProb = 10, weatherCode = 2)
        val rec = recommend(w)
        assertTrue("light jumper" in rec.items)
        assertFalse("heavy jumper" in rec.items)
    }

    @Test
    fun `big temperature swing triggers layer note`() {
        val w = weather(feelsMin = 5.0, feelsMax = 18.0)
        val rec = recommend(w)
        assertNotNull(rec.note)
        assertTrue(rec.note!!.contains("swing"))
    }

    @Test
    fun `small swing no note`() {
        val w = weather(feelsMin = 10.0, feelsMax = 14.0)
        val rec = recommend(w)
        assertNull(rec.note)
    }

    @Test
    fun `rain code triggers wet even with low probability`() {
        val w = weather(feelsMin = 15.0, rainProb = 10, weatherCode = 61) // Light rain
        val rec = recommend(w)
        assertTrue(rec.isWet)
        assertTrue("waterproof shoes" in rec.items)
    }

    @Test
    fun `20 percent rain triggers wet shoes`() {
        val w = weather(feelsMin = 15.0, rainProb = 20, weatherCode = 0)
        val rec = recommend(w)
        assertTrue(rec.isWet)
        assertTrue("waterproof shoes" in rec.items)
    }

    @Test
    fun `19 percent rain is dry`() {
        val w = weather(feelsMin = 15.0, rainProb = 19, weatherCode = 0)
        val rec = recommend(w)
        assertFalse(rec.isWet)
        assertTrue("nice shoes" in rec.items)
    }

    // ── Weather features ──

    @Test
    fun `weatherFeatures returns correct vector`() {
        val w = weather(tempMin = 5.0, tempMax = 12.0, feelsMin = 3.0, feelsMax = 10.0,
            rainProb = 40, rainMm = 2.5, weatherCode = 61, windSpeed = 20.0)
        val f = weatherFeatures(w, 11)
        assertEquals(9, f.size)
        assertEquals(5.0, f[0], 0.01)
        assertEquals(12.0, f[1], 0.01)
        assertEquals(3.0, f[2], 0.01)
        assertEquals(10.0, f[3], 0.01)
        assertEquals(40.0, f[4], 0.01)
        assertEquals(2.5, f[5], 0.01)
        assertEquals(61.0, f[6], 0.01)
        assertEquals(20.0, f[7], 0.01)
        assertEquals(11.0, f[8], 0.01)
    }

    // ── Helpers ──

    private fun weather(
        tempMin: Double = 10.0, tempMax: Double = 15.0,
        feelsMin: Double = 8.0, feelsMax: Double = 13.0,
        rainProb: Int = 0, rainMm: Double = 0.0,
        weatherCode: Int = 0, windSpeed: Double = 10.0,
    ) = Weather(
        tempMin = tempMin, tempMax = tempMax,
        feelsMin = feelsMin, feelsMax = feelsMax,
        rainProb = rainProb, rainMm = rainMm,
        weatherCode = weatherCode, windSpeed = windSpeed,
        location = "test", phrase = "test",
    )
}
