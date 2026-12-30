package com.mustafadroid.app.core

/** Karekod üretir (ISO 18004, bayt kipi, M düzeyi hata düzeltme). Sonuç: true koyu kare. Kütüphane eklememek için burada. */
object QrCode {
    /** Düzeltme düzeyi sırası L, M, Q, H; her satırda 40 sürüm. */
    internal val eccLens = arrayOf(
        intArrayOf(7, 10, 15, 20, 26, 18, 20, 24, 30, 18, 20, 24, 26, 30, 22, 24, 28, 30, 28, 28, 28, 28, 30, 30, 26, 28, 30, 30, 30, 30, 30, 30, 30, 30, 30, 30, 30, 30, 30, 30),
        intArrayOf(10, 16, 26, 18, 24, 16, 18, 22, 22, 26, 30, 22, 22, 24, 24, 28, 28, 26, 26, 26, 26, 28, 28, 28, 28, 28, 28, 28, 28, 28, 28, 28, 28, 28, 28, 28, 28, 28, 28, 28),
        intArrayOf(13, 22, 18, 26, 18, 24, 18, 22, 20, 24, 28, 26, 24, 20, 30, 24, 28, 28, 26, 30, 28, 30, 30, 30, 30, 28, 30, 30, 30, 30, 30, 30, 30, 30, 30, 30, 30, 30, 30, 30),
        intArrayOf(17, 28, 22, 16, 22, 28, 26, 26, 24, 28, 24, 28, 22, 24, 24, 30, 28, 28, 26, 28, 30, 24, 30, 30, 30, 30, 30, 30, 30, 30, 30, 30, 30, 30, 30, 30, 30, 30, 30, 30))
    internal val blockCounts = arrayOf(
        intArrayOf(1, 1, 1, 1, 1, 2, 2, 2, 2, 4, 4, 4, 4, 4, 6, 6, 6, 6, 7, 8, 8, 9, 9, 10, 12, 12, 12, 13, 14, 15, 16, 17, 18, 19, 19, 20, 21, 22, 24, 25),
        intArrayOf(1, 1, 1, 2, 2, 4, 4, 4, 5, 5, 5, 8, 9, 9, 10, 10, 11, 13, 14, 16, 17, 17, 18, 20, 21, 23, 25, 26, 28, 29, 31, 33, 35, 37, 38, 40, 43, 45, 47, 49),
        intArrayOf(1, 1, 2, 2, 4, 4, 6, 6, 8, 8, 8, 10, 12, 16, 12, 17, 16, 18, 21, 20, 23, 23, 25, 27, 29, 34, 34, 35, 38, 40, 43, 45, 48, 51, 53, 56, 59, 62, 65, 68),
        intArrayOf(1, 1, 2, 4, 4, 4, 5, 6, 8, 8, 11, 11, 16, 16, 18, 16, 19, 21, 25, 25, 25, 34, 30, 32, 35, 37, 40, 42, 45, 48, 51, 54, 57, 60, 63, 66, 70, 74, 77, 81))
    private val eccLen = eccLens[1]
    private val blocks = blockCounts[1]

    /** Beş bitlik biçim bilgisinin (düzey ve maske) karekoddaki 15 bitlik hâli. */
    internal fun formatBits(d: Int): Int { var rem = d; repeat(10) { rem = (rem shl 1) xor ((rem ushr 9) * 0x537) }; return ((d shl 10) or rem) xor 0x5412 }

    /** Çizimin tersi: karelerdeki kod sözcükleri. */
    internal fun read(cells: Array<BooleanArray>, v: Int, mask: Int): IntArray {
        val out = IntArray(rawCodewords(v))
        Grid(v).walk(mask) { i, x, y, flip -> if (i < out.size * 8 && cells[y][x] != flip) out[i ushr 3] = out[i ushr 3] or (1 shl (7 - (i and 7))) }
        return out
    }

    private fun rawCodewords(v: Int): Int {
        var r = (16 * v + 128) * v + 64
        if (v >= 2) { val n = v / 7 + 2; r -= (25 * n - 10) * n - 55; if (v >= 7) r -= 36 }
        return r / 8
    }
    private fun dataLen(v: Int) = rawCodewords(v) - eccLen[v - 1] * blocks[v - 1]

    fun encode(text: String): Array<BooleanArray> {
        val data = text.encodeToByteArray()
        val v = (1..40).firstOrNull { 4 + (if (it < 10) 8 else 16) + data.size * 8 <= dataLen(it) * 8 } ?: error("metin karekoda sığmıyor")
        val bits = ArrayList<Boolean>()
        fun put(value: Int, n: Int) { for (i in n - 1 downTo 0) bits += (value shr i) and 1 == 1 }
        // UTF-8 olduğu belirtilmezse Türkçe harfleri bazı okuyucular bozuk gösterir; yer varsa eklenir.
        val eci = data.any { it < 0 } && 12 + 4 + (if (v < 10) 8 else 16) + data.size * 8 <= dataLen(v) * 8
        if (eci) { put(7, 4); put(26, 8) }
        put(4, 4); put(data.size, if (v < 10) 8 else 16); data.forEach { put(it.toInt() and 255, 8) }
        val capacity = dataLen(v) * 8
        put(0, minOf(4, capacity - bits.size)); while (bits.size % 8 != 0) bits += false
        var pad = 0xEC
        while (bits.size < capacity) { put(pad, 8); pad = pad xor 0xEC xor 0x11 }
        val words = IntArray(bits.size / 8) { i -> (0 until 8).fold(0) { a, j -> a * 2 + if (bits[i * 8 + j]) 1 else 0 } }
        val all = interleave(words, v)
        return (0 until 8).map { Grid(v).apply { draw(all, it) }.cells }.minBy(::penalty)
    }

    private fun interleave(data: IntArray, v: Int): IntArray {
        val n = blocks[v - 1]; val ecc = eccLen[v - 1]; val raw = rawCodewords(v)
        val short = n - raw % n; val shortLen = raw / n - ecc
        val gen = generator(ecc)
        var k = 0
        val parts = List(n) { i -> val len = shortLen + if (i < short) 0 else 1; data.copyOfRange(k, k + len).also { k += len } }
        val eccs = parts.map { remainder(it, gen) }
        val out = ArrayList<Int>(raw)
        for (i in 0..shortLen) parts.forEach { if (i < it.size) out += it[i] }
        for (i in 0 until ecc) eccs.forEach { out += it[i] }
        return out.toIntArray()
    }

    private fun mul(a: Int, b: Int): Int { var z = 0; for (i in 7 downTo 0) { z = (z shl 1) xor ((z ushr 7) * 0x11D); z = z xor ((b ushr i) and 1) * a }; return z }
    private fun generator(n: Int): IntArray {
        val r = IntArray(n).also { it[n - 1] = 1 }
        var root = 1
        repeat(n) { for (j in 0 until n) { r[j] = mul(r[j], root); if (j + 1 < n) r[j] = r[j] xor r[j + 1] }; root = mul(root, 2) }
        return r
    }
    private fun remainder(data: IntArray, gen: IntArray): IntArray {
        val r = IntArray(gen.size)
        for (b in data) { val f = b xor r[0]; for (i in 0 until r.size - 1) r[i] = r[i + 1]; r[r.size - 1] = 0; for (i in r.indices) r[i] = r[i] xor mul(gen[i], f) }
        return r
    }

    private class Grid(val v: Int) {
        val size = v * 4 + 17
        val cells = Array(size) { BooleanArray(size) } // [y][x]
        private val fixed = Array(size) { BooleanArray(size) }
        private fun set(x: Int, y: Int, on: Boolean) { cells[y][x] = on; fixed[y][x] = true }

        fun draw(words: IntArray, mask: Int) {
            for (i in 0 until size) { set(6, i, i % 2 == 0); set(i, 6, i % 2 == 0) }
            for ((cx, cy) in listOf(3 to 3, size - 4 to 3, 3 to size - 4)) for (dy in -4..4) for (dx in -4..4) {
                val x = cx + dx; val y = cy + dy; val d = maxOf(kotlin.math.abs(dx), kotlin.math.abs(dy))
                if (x in 0 until size && y in 0 until size) set(x, y, d != 2 && d != 4)
            }
            val at = align()
            for (i in at.indices) for (j in at.indices) if (!(i == 0 && j == 0 || i == 0 && j == at.lastIndex || i == at.lastIndex && j == 0))
                for (dy in -2..2) for (dx in -2..2) set(at[i] + dx, at[j] + dy, maxOf(kotlin.math.abs(dx), kotlin.math.abs(dy)) != 1)
            format(mask); version()
            fill(mask) { i, x, y, flip -> cells[y][x] = (i < words.size * 8 && (words[i ushr 3] ushr (7 - (i and 7))) and 1 == 1) != flip }
        }

        /** Veri karelerini sırasıyla dolaşır. */
        fun walk(mask: Int, visit: (i: Int, x: Int, y: Int, flip: Boolean) -> Unit) { draw(IntArray(0), mask); fill(mask, visit) }

        private fun fill(mask: Int, visit: (i: Int, x: Int, y: Int, flip: Boolean) -> Unit) {
            var i = 0
            var right = size - 1
            while (right >= 1) {
                if (right == 6) right = 5
                for (vert in 0 until size) for (j in 0..1) {
                    val x = right - j
                    val y = if ((right + 1) and 2 == 0) size - 1 - vert else vert
                    if (fixed[y][x]) continue
                    val flip = when (mask) {
                        0 -> (x + y) % 2 == 0; 1 -> y % 2 == 0; 2 -> x % 3 == 0; 3 -> (x + y) % 3 == 0; 4 -> (x / 3 + y / 2) % 2 == 0
                        5 -> x * y % 2 + x * y % 3 == 0; 6 -> (x * y % 2 + x * y % 3) % 2 == 0; else -> ((x + y) % 2 + x * y % 3) % 2 == 0
                    }
                    visit(i++, x, y, flip)
                }
                right -= 2
            }
        }

        private fun align(): IntArray {
            if (v == 1) return IntArray(0)
            val n = v / 7 + 2
            val step = (v * 8 + n * 3 + 5) / (n * 4 - 4) * 2
            return IntArray(n) { if (it == 0) 6 else size - 7 - (n - 1 - it) * step }
        }

        private fun format(mask: Int) {
            val bits = formatBits(mask) // M düzeyinin biçim biti 0
            fun b(i: Int) = (bits ushr i) and 1 == 1
            for (i in 0..5) set(8, i, b(i))
            set(8, 7, b(6)); set(8, 8, b(7)); set(7, 8, b(8))
            for (i in 9..14) set(14 - i, 8, b(i))
            for (i in 0..7) set(size - 1 - i, 8, b(i))
            for (i in 8..14) set(8, size - 15 + i, b(i))
            set(8, size - 8, true)
        }

        private fun version() {
            if (v < 7) return
            var rem = v
            repeat(12) { rem = (rem shl 1) xor ((rem ushr 11) * 0x1F25) }
            val bits = (v shl 12) or rem
            for (i in 0 until 18) { val on = (bits ushr i) and 1 == 1; val a = size - 11 + i % 3; val b = i / 3; set(a, b, on); set(b, a, on) }
        }
    }

    /** Uzun tek renk şeritler ve 2x2 bloklar okumayı zorlaştırır. */
    private fun penalty(c: Array<BooleanArray>): Int {
        val n = c.size
        var p = 0
        for (dir in 0..1) for (a in 0 until n) {
            var run = 1
            for (b in 1..n) {
                val same = b < n && (if (dir == 0) c[a][b] == c[a][b - 1] else c[b][a] == c[b - 1][a])
                if (same) run++ else { if (run >= 5) p += run - 2; run = 1 }
            }
        }
        for (y in 1 until n) for (x in 1 until n) if (c[y][x] == c[y - 1][x] && c[y][x] == c[y][x - 1] && c[y][x] == c[y - 1][x - 1]) p += 3
        return p
    }
}

/** Ekran görüntüsünde küçük bir resmi arar. */
object ImageFind {
    /** Bulunan yerin ortası (piksel) ya da null. Resim aynı telefonun ekran görüntüsünden kesilmiş olmalı; boyut değişimi aranmaz. */
    fun find(screen: IntArray, w: Int, h: Int, image: IntArray, iw: Int, ih: Int, tolerance: Int): Pair<Int, Int>? {
        if (iw > w || ih > h || iw < 1 || ih < 1) return null
        val points = buildList { for (j in 0 until 12) for (i in 0 until 12) add((i * (iw - 1) / 11) to (j * (ih - 1) / 11)) }.distinct()
            // Renkçe en ayırt edici noktalar önce: yanlış yer erken elenir.
            .let { l -> val avg = l.map { image[it.second * iw + it.first] }.let { c -> intArrayOf(c.sumOf { it shr 16 and 255 } / c.size, c.sumOf { it shr 8 and 255 } / c.size, c.sumOf { it and 255 } / c.size) }
                l.sortedByDescending { diff(image[it.second * iw + it.first], (avg[0] shl 16) or (avg[1] shl 8) or avg[2]) } }
        val limit = points.size * tolerance
        var best: Pair<Int, Int>? = null
        var bestSum = limit + 1
        for (y in 0..h - ih) for (x in 0..w - iw) {
            var sum = 0
            for ((px, py) in points) { sum += diff(screen[(y + py) * w + x + px], image[py * iw + px]); if (sum >= bestSum) break }
            if (sum < bestSum) { bestSum = sum; best = x + iw / 2 to y + ih / 2; if (sum == 0) return best }
        }
        return best
    }

    /** 0 aynı, 255 zıt. */
    fun diff(a: Int, b: Int) = (kotlin.math.abs((a shr 16 and 255) - (b shr 16 and 255)) + kotlin.math.abs((a shr 8 and 255) - (b shr 8 and 255)) + kotlin.math.abs((a and 255) - (b and 255))) / 3
}
