package com.mustafadroid.app.core

import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.roundToInt

/** Resimdeki karekodu çözer (ISO 18004, 1-40. sürüm). Kütüphane eklememek için burada; hiçbir yere bağlanmaz. */
object QrRead {
    private class Bits(val w: Int, val h: Int, val on: BooleanArray) {
        fun at(x: Double, y: Double): Boolean { val i = x.toInt(); val j = y.toInt(); return x >= 0 && y >= 0 && i < w && j < h && on[j * w + i] }
    }
    private class Mark(var x: Double, var y: Double, var size: Double, var hits: Int = 1)

    /** [argb]: satır satır pikseller. Karekod bulunamazsa null. */
    fun read(argb: IntArray, w: Int, h: Int): String? {
        val gray = IntArray(w * h) { val c = argb[it]; ((c shr 16 and 255) * 77 + (c shr 8 and 255) * 151 + (c and 255) * 28) shr 8 }
        // Gölgeli fotoğrafta yerel, düz ekran görüntüsünde genel eşik daha iyi; koyu temada renkler ters olabilir.
        for (b in sequence { yield(local(gray, w, h)); yield(global(gray, w, h)) }) {
            decode(b)?.let { return it }
            decode(Bits(w, h, BooleanArray(w * h) { !b.on[it] }))?.let { return it }
        }
        return null
    }

    private fun local(g: IntArray, w: Int, h: Int): Bits {
        val sum = LongArray((w + 1) * (h + 1))
        for (y in 0 until h) { var row = 0L; for (x in 0 until w) { row += g[y * w + x]; sum[(y + 1) * (w + 1) + x + 1] = sum[y * (w + 1) + x + 1] + row } }
        val r = maxOf(8, maxOf(w, h) / 12)
        return Bits(w, h, BooleanArray(w * h) { i ->
            val x = i % w; val y = i / w
            val x0 = maxOf(0, x - r); val x1 = minOf(w, x + r + 1); val y0 = maxOf(0, y - r); val y1 = minOf(h, y + r + 1)
            val s = sum[y1 * (w + 1) + x1] - sum[y0 * (w + 1) + x1] - sum[y1 * (w + 1) + x0] + sum[y0 * (w + 1) + x0]
            g[i].toLong() * (x1 - x0) * (y1 - y0) * 100 < s * 92
        })
    }

    private fun global(g: IntArray, w: Int, h: Int): Bits {
        val count = IntArray(256); g.forEach { count[it]++ }
        val all = g.sumOf { it.toLong() }
        var best = -1.0; var cut = 128; var n = 0L; var s = 0L
        for (t in 0..254) {
            n += count[t]; s += t.toLong() * count[t]
            if (n == 0L || n == g.size.toLong()) continue
            val d = s.toDouble() / n - (all - s).toDouble() / (g.size - n)
            val v = d * d * n * (g.size - n)
            if (v > best) { best = v; cut = t }
        }
        return Bits(w, h, BooleanArray(g.size) { g[it] <= cut })
    }

    /** Köşe karelerinin ortasından geçen her doğruda siyah-beyaz uzunluklar 1:1:3:1:1'dir. */
    private fun ratio(r: DoubleArray): Boolean {
        val m = r.sum() / 7
        return m >= 1 && abs(r[2] - 3 * m) < 1.5 * m && listOf(0, 1, 3, 4).all { abs(r[it] - m) < 0.65 * m }
    }

    /** Verilen yönde ortayı düzeltir: kayma ve toplam uzunluk; desen yoksa null. */
    private fun cross(b: Bits, x: Double, y: Double, ux: Double, uy: Double): Pair<Double, Double>? {
        if (!b.at(x, y)) return null
        val limit = maxOf(b.w, b.h) / 2.0
        fun side(s: Int): DoubleArray {
            val out = DoubleArray(3); var t = 0.0
            for (k in 0..2) { val from = t; while (t < limit && b.at(x + s * t * ux, y + s * t * uy) == (k != 1)) t += 0.5; out[k] = t - from }
            return out
        }
        val p = side(1); val n = side(-1)
        val r = doubleArrayOf(n[2], n[1], n[0] + p[0], p[1], p[2])
        return if (ratio(r)) (p[0] - n[0]) / 2 to r.sum() else null
    }

    private fun marks(b: Bits): List<Mark> {
        val out = ArrayList<Mark>()
        val starts = IntArray(b.w + 2)
        for (y in 0 until b.h step maxOf(1, b.h / 900)) {
            var n = 0; var last = false
            for (x in 0 until b.w) { val v = b.on[y * b.w + x]; if (v != last) { starts[n++] = x; last = v } }
            starts[n] = b.w
            // Çift sıradakiler siyah başlar.
            for (i in 0..n - 5 step 2) {
                if (!ratio(DoubleArray(5) { (starts[i + it + 1] - starts[i + it]).toDouble() })) continue
                var cx = (starts[i + 2] + starts[i + 3]) / 2.0; var cy = y + 0.5
                val v = cross(b, cx, cy, 0.0, 1.0) ?: continue; cy += v.first
                val u = cross(b, cx, cy, 1.0, 0.0) ?: continue; cx += u.first
                val size = (u.second + v.second) / 2
                val same = out.firstOrNull { hypot(it.x - cx, it.y - cy) < size / 3 }
                if (same == null) out += Mark(cx, cy, size)
                else { same.x += (cx - same.x) / (same.hits + 1); same.y += (cy - same.y) / (same.hits + 1); same.size += (size - same.size) / (same.hits + 1); same.hits++ }
            }
        }
        return out.sortedByDescending { it.hits }.take(14)
    }

    private fun decode(b: Bits): String? {
        val m = marks(b)
        val sets = ArrayList<Pair<Double, List<Mark>>>()
        for (i in m.indices) for (j in i + 1 until m.size) for (k in j + 1 until m.size) {
            val t = listOf(m[i], m[j], m[k])
            if (t.maxOf { it.size } > 1.8 * t.minOf { it.size }) continue
            // Köşe, en uzun kenarın karşısındakidir.
            val a = t.minBy { p -> val o = t - p; (o[0].x - p.x) * (o[1].x - p.x) + (o[0].y - p.y) * (o[1].y - p.y) }
            var (p, q) = (t - a)
            if ((p.x - a.x) * (q.y - a.y) - (p.y - a.y) * (q.x - a.x) < 0) p = q.also { q = p }
            val ap = hypot(p.x - a.x, p.y - a.y); val aq = hypot(q.x - a.x, q.y - a.y)
            val cos = ((p.x - a.x) * (q.x - a.x) + (p.y - a.y) * (q.y - a.y)) / (ap * aq)
            val skew = abs(cos) + abs(ap - aq) / maxOf(ap, aq)
            if (skew < 0.9 && minOf(ap, aq) > a.size) sets += skew to listOf(a, p, q)
        }
        return sets.sortedBy { it.first }.take(24).firstNotNullOfOrNull { attempt(b, it.second) }
    }

    private fun attempt(b: Bits, t: List<Mark>): String? {
        val (a, p, q) = t
        /** İki köşe arasındaki uzunluğun kaç kare olduğu. */
        fun modules(f: Mark, g: Mark): Double? {
            val d = hypot(g.x - f.x, g.y - f.y); val ux = (g.x - f.x) / d; val uy = (g.y - f.y) / d
            val s = listOfNotNull(cross(b, f.x, f.y, ux, uy)?.second, cross(b, g.x, g.y, ux, uy)?.second)
            return if (s.isEmpty()) null else d / (s.average() / 7)
        }
        val guess = listOfNotNull(modules(a, p), modules(a, q)).ifEmpty { return null }.average() + 7
        val v0 = ((guess - 17) / 4).roundToInt()
        for (v in listOf(v0, v0 + 1, v0 - 1, v0 + 2, v0 - 2, v0 + 3, v0 - 3)) if (v in 1..40) {
            val n = v * 4 + 17
            val d = n - 7.0
            fun flat(u: Double, w: Double) = (a.x + (p.x - a.x) * (u - 3.5) / d + (q.x - a.x) * (w - 3.5) / d) to (a.y + (p.y - a.y) * (u - 3.5) / d + (q.y - a.y) * (w - 3.5) / d)
            val from = listOf(3.5 to 3.5, n - 3.5 to 3.5, 3.5 to n - 3.5)
            val to = listOf(a.x to a.y, p.x to p.y, q.x to q.y)
            val fixed = if (v > 1) corner(b, n, ::flat) else null
            // En küçük sürümde hizalama karesi yok; dördüncü köşe birkaç yerde denenir.
            val nudges = if (v == 1) (-4..4).flatMap { i -> (-4..4).map { j -> i / 2.0 to j / 2.0 } }.sortedBy { hypot(it.first, it.second) } else listOf(0.0 to 0.0)
            val maps = listOfNotNull(fixed?.let { plane(from + (n - 6.5 to n - 6.5), to + it) }) + nudges.mapNotNull { (i, j) -> plane(from + (n - 3.5 to n - 3.5), to + flat(n - 3.5 + i, n - 3.5 + j)) }
            for (map in maps) {
                val cells = Array(n) { y -> BooleanArray(n) { x ->
                    // Tek piksellik lekeye karşı beş nokta.
                    listOf(0.0 to 0.0, 0.2 to 0.0, -0.2 to 0.0, 0.0 to 0.2, 0.0 to -0.2).count { (i, j) -> map(x + 0.5 + i, y + 0.5 + j).let { b.at(it.first, it.second) } } >= 3
                } }
                runCatching { text(cells, v) }.getOrNull()?.let { return it }
            }
        }
        return null
    }

    /** Sağ alttaki küçük hizalama karesi; eğik çekilmiş fotoğrafı düzeltir. */
    private fun corner(b: Bits, n: Int, flat: (Double, Double) -> Pair<Double, Double>): Pair<Double, Double>? {
        var best = 21; var sx = 0.0; var sy = 0.0; var c = 0
        val reach = minOf(24, maxOf(8, n / 4))
        for (i in -reach..reach) for (j in -reach..reach) {
            val u = n - 6.5 + i / 4.0 * (if (reach > 8) 2 else 1); val w = n - 6.5 + j / 4.0 * (if (reach > 8) 2 else 1)
            var hit = 0
            for (y in -2..2) for (x in -2..2) { val (px, py) = flat(u + x, w + y); if (b.at(px, py) == (maxOf(abs(x), abs(y)) != 1)) hit++ }
            if (hit > best) { best = hit; sx = 0.0; sy = 0.0; c = 0 }
            if (hit == best && best > 21) { val (px, py) = flat(u, w); sx += px; sy += py; c++ }
        }
        return if (c == 0) null else sx / c to sy / c
    }

    /** Dört noktadan perspektif dönüşümü. */
    private fun plane(from: List<Pair<Double, Double>>, to: List<Pair<Double, Double>>): ((Double, Double) -> Pair<Double, Double>)? {
        val m = Array(8) { DoubleArray(9) }
        for (i in 0..3) { val (u, v) = from[i]; val (x, y) = to[i]; m[2 * i] = doubleArrayOf(u, v, 1.0, 0.0, 0.0, 0.0, -u * x, -v * x, x); m[2 * i + 1] = doubleArrayOf(0.0, 0.0, 0.0, u, v, 1.0, -u * y, -v * y, y) }
        for (c in 0..7) {
            val r = (c..7).maxBy { abs(m[it][c]) }
            if (abs(m[r][c]) < 1e-9) return null
            m[c] = m[r].also { m[r] = m[c] }
            for (k in 0..7) if (k != c) { val f = m[k][c] / m[c][c]; for (j in c..8) m[k][j] -= f * m[c][j] }
        }
        val s = DoubleArray(8) { m[it][8] / m[it][it] }
        return { u, v -> val z = s[6] * u + s[7] * v + 1; (s[0] * u + s[1] * v + s[2]) / z to (s[3] * u + s[4] * v + s[5]) / z }
    }

    // --- Karelerden metne ---
    /** Düzeltilemeyecek kadar bozuksa hata verir; yanlış metin dönmez. */
    internal fun text(cells: Array<BooleanArray>, v: Int): String {
        val n = cells.size
        fun bit(x: Int, y: Int) = if (cells[y][x]) 1 else 0
        var f1 = 0; var f2 = 0
        for (i in 0..14) {
            f1 = f1 or (when { i < 6 -> bit(8, i); i == 6 -> bit(8, 7); i == 7 -> bit(8, 8); i == 8 -> bit(7, 8); else -> bit(14 - i, 8) } shl i)
            f2 = f2 or ((if (i < 8) bit(n - 1 - i, 8) else bit(8, n - 15 + i)) shl i)
        }
        val (format, wrong) = (0..31).map { d -> d to minOf(Integer.bitCount(QrCode.formatBits(d) xor f1), Integer.bitCount(QrCode.formatBits(d) xor f2)) }.minBy { it.second }
        if (wrong > 3) error("biçim okunamadı")
        val raw = QrCode.read(cells, v, format and 7)
        val level = intArrayOf(1, 0, 3, 2)[format shr 3] // Biçimdeki sıra M, L, H, Q
        val ecc = QrCode.eccLens[level][v - 1]; val blocks = QrCode.blockCounts[level][v - 1]
        val short = blocks - raw.size % blocks; val shortLen = raw.size / blocks - ecc
        val parts = List(blocks) { IntArray(shortLen + (if (it < short) 0 else 1) + ecc) }
        var k = 0
        for (i in 0..shortLen) parts.forEachIndexed { b, p -> if (i < shortLen || b >= short) p[i] = raw[k++] }
        for (i in 0 until ecc) parts.forEach { it[it.size - ecc + i] = raw[k++] }
        parts.forEach { repair(it, ecc) }
        return segments(parts.flatMap { it.take(it.size - ecc) }, v)
    }

    private val exp = IntArray(512).also { e -> var x = 1; for (i in 0 until 255) { e[i] = x; e[i + 255] = x; x = x shl 1; if (x > 255) x = x xor 0x11D } }
    private val log = IntArray(256).also { l -> for (i in 0 until 255) l[exp[i]] = i }
    private fun mul(a: Int, b: Int) = if (a == 0 || b == 0) 0 else exp[log[a] + log[b]]
    private fun div(a: Int, b: Int) = if (a == 0) 0 else exp[log[a] - log[b] + 255]

    /** Reed-Solomon: ecc/2 hatalı bayta kadar yerinde düzeltir. */
    private fun repair(m: IntArray, ecc: Int) {
        fun syndromes() = IntArray(ecc) { i -> m.fold(0) { a, c -> mul(a, exp[i]) xor c } }
        val s = syndromes()
        if (s.all { it == 0 }) return
        var loc = IntArray(ecc + 1).also { it[0] = 1 }; var prev = loc.copyOf(); var len = 0; var gap = 1; var last = 1
        for (i in 0 until ecc) {
            var d = s[i]; for (j in 1..len) d = d xor mul(loc[j], s[i - j])
            if (d == 0) { gap++; continue }
            val keep = loc.copyOf(); val c = div(d, last)
            for (j in 0..ecc - gap) loc[j + gap] = loc[j + gap] xor mul(c, prev[j])
            if (2 * len <= i) { len = i + 1 - len; prev = keep; last = d; gap = 1 } else gap++
        }
        if (len > ecc / 2) error("çok hasarlı")
        val omega = IntArray(ecc) { i -> (0..minOf(i, len)).fold(0) { a, j -> a xor mul(loc[j], s[i - j]) } }
        var found = 0
        for (pos in m.indices) {
            val e = m.size - 1 - pos
            if (e > 254) continue
            val inv = (255 - e) % 255 // Konumun tersi
            fun eval(p: IntArray) = p.indices.fold(0) { a, j -> a xor mul(p[j], exp[inv * j % 255]) }
            if (eval(loc) != 0) continue
            // Türevde yalnız tek dereceliler kalır.
            val slope = (1..len step 2).fold(0) { a, j -> a xor mul(loc[j], exp[inv * (j - 1) % 255]) }
            if (slope == 0) error("çok hasarlı")
            m[pos] = m[pos] xor mul(exp[e % 255], div(eval(omega), slope))
            found++
        }
        if (found != len || syndromes().any { it != 0 }) error("çok hasarlı")
    }

    private const val ALNUM = "0123456789ABCDEFGHIJKLMNOPQRSTUVWXYZ $%*+-./:"
    private fun segments(data: List<Int>, v: Int): String {
        var at = 0
        fun left() = data.size * 8 - at
        fun take(n: Int): Int { if (n > left()) error("veri eksik"); var r = 0; repeat(n) { r = r * 2 + (data[at shr 3] shr (7 - (at and 7)) and 1); at++ }; return r }
        fun count(a: Int, b: Int, c: Int) = take(if (v < 10) a else if (v < 27) b else c)
        val out = StringBuilder()
        var set = 0
        while (left() >= 4) when (take(4)) {
            0 -> break
            1 -> { var n = count(10, 12, 14); while (n > 0) { val k = minOf(3, n); out.append(take(k * 3 + 1).toString().padStart(k, '0')); n -= k } }
            2 -> { var n = count(9, 11, 13); while (n > 0) { if (n > 1) { val x = take(11); out.append(ALNUM[x / 45]).append(ALNUM[x % 45]); n -= 2 } else { out.append(ALNUM[take(6)]); n-- } } }
            3 -> take(16)
            4 -> {
                val bytes = ByteArray(count(8, 16, 16)) { take(8).toByte() }
                // Çoğu üretici UTF-8 yazar ama belirtmez.
                out.append(if (set == 20) String(bytes, charset("Shift_JIS")) else if (set == 1 || set == 3) String(bytes, Charsets.ISO_8859_1) else bytes.decodeToString().let { if ('\uFFFD' in it) String(bytes, Charsets.ISO_8859_1) else it })
            }
            5 -> Unit
            7 -> set = take(8).let { a -> if (a < 128) a else if (a < 192) (a and 63 shl 8) or take(8) else (a and 31 shl 16) or take(16) }
            8 -> repeat(count(8, 10, 12)) { val x = take(13); val c = (x / 0xC0 shl 8 or x % 0xC0).let { it + if (it < 0x1F00) 0x8140 else 0xC140 }; out.append(String(byteArrayOf((c shr 8).toByte(), c.toByte()), charset("Shift_JIS"))) }
            9 -> take(8)
            else -> error("bilinmeyen kip")
        }
        return out.toString()
    }
}
