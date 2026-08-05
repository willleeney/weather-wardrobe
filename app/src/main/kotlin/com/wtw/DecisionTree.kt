package com.wtw

import org.json.JSONObject

/**
 * Minimal CART decision tree. Trains on-device, serialises to JSON.
 * One tree per clothing category (coat, top, bottoms, shoes).
 */
class DecisionTree private constructor(private val root: Node) {

    sealed class Node {
        data class Split(val fi: Int, val thr: Double, val l: Node, val r: Node) : Node()
        data class Leaf(val label: String) : Node()
    }

    fun predict(f: DoubleArray): String {
        var n = root
        while (n is Node.Split) n = if (f[n.fi] <= n.thr) n.l else n.r
        return (n as Node.Leaf).label
    }

    fun toJson(): JSONObject = enc(root)

    companion object {

        private const val MAX_DEPTH = 6
        private const val MIN_LEAF = 2

        fun train(features: List<DoubleArray>, labels: List<String>): DecisionTree? {
            if (features.isEmpty()) return null
            val root = split(features, labels, 0) ?: return null
            return DecisionTree(root)
        }

        fun fromJson(j: JSONObject): DecisionTree = DecisionTree(dec(j))

        /* ---- tree building ---- */

        private fun split(X: List<DoubleArray>, Y: List<String>, depth: Int): Node? {
            if (Y.isEmpty()) return null
            if (Y.distinct().size == 1) return Node.Leaf(Y[0])
            if (depth >= MAX_DEPTH || Y.size < MIN_LEAF) return Node.Leaf(majority(Y))

            val nf = X[0].size
            var bestGini = Double.MAX_VALUE
            var bestFi = 0
            var bestThr = 0.0
            var bestL = listOf<Int>()
            var bestR = listOf<Int>()

            for (f in 0 until nf) {
                val vals = X.map { it[f] }.distinct().sorted()
                for (i in 0 until vals.size - 1) {
                    val thr = (vals[i] + vals[i + 1]) / 2.0
                    val li = X.indices.filter { X[it][f] <= thr }
                    val ri = X.indices.filter { X[it][f] > thr }
                    if (li.isEmpty() || ri.isEmpty()) continue
                    val g = wGini(li.map { Y[it] }, ri.map { Y[it] })
                    if (g < bestGini) { bestGini = g; bestFi = f; bestThr = thr; bestL = li; bestR = ri }
                }
            }

            if (bestL.isEmpty() || bestR.isEmpty()) return Node.Leaf(majority(Y))

            val left = split(bestL.map { X[it] }, bestL.map { Y[it] }, depth + 1)
                ?: return Node.Leaf(majority(Y))
            val right = split(bestR.map { X[it] }, bestR.map { Y[it] }, depth + 1)
                ?: return Node.Leaf(majority(Y))

            return Node.Split(bestFi, bestThr, left, right)
        }

        private fun gini(labels: List<String>): Double {
            val n = labels.size.toDouble()
            return 1.0 - labels.groupingBy { it }.eachCount().values.sumOf { (it / n) * (it / n) }
        }

        private fun wGini(l: List<String>, r: List<String>): Double {
            val n = (l.size + r.size).toDouble()
            return (l.size / n) * gini(l) + (r.size / n) * gini(r)
        }

        private fun majority(labels: List<String>): String =
            labels.groupingBy { it }.eachCount().maxByOrNull { it.value }!!.key

        /* ---- JSON ---- */

        private fun enc(n: Node): JSONObject = JSONObject().apply {
            when (n) {
                is Node.Split -> {
                    put("t", "s"); put("f", n.fi); put("v", n.thr)
                    put("l", enc(n.l)); put("r", enc(n.r))
                }
                is Node.Leaf -> { put("t", "l"); put("c", n.label) }
            }
        }

        private fun dec(j: JSONObject): Node = when (j.getString("t")) {
            "s" -> Node.Split(j.getInt("f"), j.getDouble("v"), dec(j.getJSONObject("l")), dec(j.getJSONObject("r")))
            else -> Node.Leaf(j.getString("c"))
        }
    }
}
