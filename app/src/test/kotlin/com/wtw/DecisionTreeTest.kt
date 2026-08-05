package com.wtw

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class DecisionTreeTest {

    @Test
    fun `train on single class returns leaf`() {
        val X = listOf(doubleArrayOf(1.0), doubleArrayOf(2.0), doubleArrayOf(3.0))
        val Y = listOf("a", "a", "a")
        val tree = DecisionTree.train(X, Y)!!
        assertEquals("a", tree.predict(doubleArrayOf(5.0)))
    }

    @Test
    fun `train returns null on empty data`() {
        assertNull(DecisionTree.train(emptyList(), emptyList()))
    }

    @Test
    fun `train learns a simple threshold split`() {
        // below 5 -> "cold", above 5 -> "warm"
        val X = listOf(
            doubleArrayOf(1.0), doubleArrayOf(2.0), doubleArrayOf(3.0),
            doubleArrayOf(7.0), doubleArrayOf(8.0), doubleArrayOf(9.0),
        )
        val Y = listOf("cold", "cold", "cold", "warm", "warm", "warm")
        val tree = DecisionTree.train(X, Y)!!

        assertEquals("cold", tree.predict(doubleArrayOf(0.0)))
        assertEquals("cold", tree.predict(doubleArrayOf(4.0)))
        assertEquals("warm", tree.predict(doubleArrayOf(6.0)))
        assertEquals("warm", tree.predict(doubleArrayOf(10.0)))
    }

    @Test
    fun `train learns two-feature split`() {
        // feature 0 < 5 -> "a", feature 1 < 5 -> "b", else "c"
        val X = listOf(
            doubleArrayOf(2.0, 8.0), doubleArrayOf(3.0, 7.0),
            doubleArrayOf(7.0, 2.0), doubleArrayOf(8.0, 3.0),
            doubleArrayOf(7.0, 8.0), doubleArrayOf(8.0, 7.0),
        )
        val Y = listOf("a", "a", "b", "b", "c", "c")
        val tree = DecisionTree.train(X, Y)!!

        assertEquals("a", tree.predict(doubleArrayOf(1.0, 9.0)))
        assertEquals("b", tree.predict(doubleArrayOf(9.0, 1.0)))
        assertEquals("c", tree.predict(doubleArrayOf(9.0, 9.0)))
    }

    @Test
    fun `serialise and deserialise roundtrips`() {
        val X = listOf(
            doubleArrayOf(1.0), doubleArrayOf(2.0),
            doubleArrayOf(8.0), doubleArrayOf(9.0),
        )
        val Y = listOf("lo", "lo", "hi", "hi")
        val tree = DecisionTree.train(X, Y)!!

        val json = tree.toJson()
        val restored = DecisionTree.fromJson(json)

        assertEquals("lo", restored.predict(doubleArrayOf(0.0)))
        assertEquals("hi", restored.predict(doubleArrayOf(10.0)))
    }

    @Test
    fun `json roundtrip via string`() {
        val X = listOf(doubleArrayOf(1.0), doubleArrayOf(9.0))
        val Y = listOf("x", "y")
        val tree = DecisionTree.train(X, Y)!!

        val jsonStr = tree.toJson().toString()
        val restored = DecisionTree.fromJson(JSONObject(jsonStr))

        assertEquals("x", restored.predict(doubleArrayOf(0.0)))
        assertEquals("y", restored.predict(doubleArrayOf(10.0)))
    }

    @Test
    fun `handles comma-joined outfit labels`() {
        val X = listOf(
            doubleArrayOf(2.0), doubleArrayOf(3.0),
            doubleArrayOf(8.0), doubleArrayOf(9.0),
        )
        val Y = listOf(
            "heavy trousers,t-shirt,warm jacket",
            "heavy trousers,t-shirt,warm jacket",
            "light trousers,t-shirt",
            "light trousers,t-shirt",
        )
        val tree = DecisionTree.train(X, Y)!!

        assertEquals("heavy trousers,t-shirt,warm jacket", tree.predict(doubleArrayOf(1.0)))
        assertEquals("light trousers,t-shirt", tree.predict(doubleArrayOf(10.0)))
    }

    @Test
    fun `majority vote on tie-ish data`() {
        val X = listOf(
            doubleArrayOf(1.0), doubleArrayOf(1.0), doubleArrayOf(1.0),
            doubleArrayOf(1.0), doubleArrayOf(1.0),
        )
        val Y = listOf("a", "a", "a", "b", "b")
        val tree = DecisionTree.train(X, Y)!!
        assertEquals("a", tree.predict(doubleArrayOf(1.0)))
    }
}
