package com.mustafadroid.app.core

import kotlinx.serialization.json.*
import java.lang.reflect.Constructor
import java.lang.reflect.InvocationHandler
import java.lang.reflect.InvocationTargetException
import java.lang.reflect.Method
import java.lang.reflect.Modifier
import java.lang.reflect.Proxy

/**
 * Kütüphanesiz, küçük Java yorumlayıcısı: değişkenler, koşullar, döngüler, metotlar, lambda, arayüzden isimsiz sınıf, dizi, try/catch.
 * Desteklenmeyen: sınıf tanımlama, soyut sınıftan türetme (telefonda yeni sınıf derlenemez), etiketli break, metot başvurusu (::).
 */
class JavaCode(
    private val names: Map<String, Any?> = emptyMap(),
    private val functions: Map<String, (List<Any?>) -> Any?> = emptyMap(),
    private val loader: ClassLoader = JavaCode::class.java.classLoader!!,
    /** Kod bittikten sonra çalışan geri çağrının hatası. */
    private val late: (String) -> Unit = {},
) {
    /** Yazım veya çalışma hatası; [cause] Java'daki asıl istisnadır. */
    class Failure(val line: Int, cause: Throwable) : RuntimeException("satır $line: " + describe(cause), cause)
    /** Süre doldu veya durduruldu; koddaki try/catch bunu yakalayamaz. */
    class Stopped(message: String) : Error(message)

    fun run(source: String, millis: Long): Any? {
        val body = Parser(Lexer(source).tokens).program()
        return timed(millis) { (exec(body, root) as? Return)?.value }
    }

    // ---- Süre ----
    private val deadline = ThreadLocal<Long?>()
    private fun <T> timed(millis: Long, block: () -> T): T {
        deadline.set(System.nanoTime() + millis * 1_000_000)
        try { return block() } catch (e: StackOverflowError) { throw Stopped("kod kendini çok fazla kez çağırdı") } finally { deadline.remove() }
    }
    private fun tick() {
        if (Thread.currentThread().isInterrupted) throw Stopped("durduruldu")
        if (System.nanoTime() - (deadline.get() ?: return) > 0) throw Stopped("süre doldu")
    }

    // ---- Değerler ----
    private class Cell(var value: Any?, val type: Class<*>?)
    private class Env(val up: Env?, val scope: Env? = null) {
        val vars = HashMap<String, Cell>()
        fun find(n: String): Cell? { var e: Env? = this; while (e != null) { e.vars[n]?.let { return it }; e = e.up }; return null }
        /** Türsüz atama, bulunduğu metodun değişkenini oluşturur. */
        val method: Env get() = scope ?: this
    }
    private object Break
    private object Continue
    private class Return(val value: Any?)
    private class TypeName(val c: Class<*>)
    private class Pack(val name: String)
    private class EnumName(val name: String)
    private inner class Fn(val params: List<Pair<TypeRef?, String>>, val body: St, val env: Env) {
        fun call(args: List<Any?>): Any? {
            if (args.size != params.size) error("${params.size} değer bekleniyordu, ${args.size} geldi")
            tick()
            val e = Env(env)
            params.forEachIndexed { i, (t, n) -> val c = t?.resolve(); e.vars[n] = Cell(if (c == null) args[i] else coerce(args[i], c), c) }
            return (body.run(e) as? Return)?.value
        }
    }
    private inner class TypeRef(val name: String, val dims: Int) {
        private val found by lazy {
            var c = primitives[name] ?: classFor(name) ?: error("sınıf bulunamadı: $name")
            repeat(dims) { c = java.lang.reflect.Array.newInstance(c, 0).javaClass }
            c
        }
        fun resolve(): Class<*> = found
    }

    private abstract class Ex { abstract fun get(e: Env): Any?; open fun ref(e: Env): Ref = error("buraya değer atanamaz") }
    private class Ref(val get: () -> Any?, val set: (Any?) -> Unit)
    private fun ex(f: (Env) -> Any?) = object : Ex() { override fun get(e: Env) = f(e) }
    private fun place(f: (Env) -> Ref) = object : Ex() { override fun get(e: Env) = f(e).get(); override fun ref(e: Env) = f(e) }

    private class St(val line: Int, val f: (Env) -> Any?) {
        fun run(e: Env): Any? = try { f(e) } catch (x: Stopped) { throw x } catch (x: Failure) { throw x } catch (x: StackOverflowError) { throw x } catch (x: Throwable) { throw Failure(line, x) }
    }
    private fun exec(list: List<St>, e: Env): Any? { for (s in list) { tick(); s.run(e)?.let { return it } }; return null }

    // ---- Sınıflar ----
    private val imports = HashMap<String, String>()
    private val packages = mutableListOf("java.lang", "java.util", "java.io", "java.math", "java.net", "java.text", "android.content", "android.os", "android.app", "android.net", "android.widget", "android.provider", "android.media")
    private val classes = HashMap<String, Class<*>?>()
    private fun load(n: String): Class<*>? = try { Class.forName(n, false, loader) } catch (_: ClassNotFoundException) { null } catch (_: LinkageError) { null }
    private fun classFor(name: String): Class<*>? = synchronized(classes) {
        classes.getOrPut(name) {
            if ('.' !in name) imports[name]?.let(::load) ?: packages.firstNotNullOfOrNull { load("$it.$name") }
            else {
                // java.util.Map.Entry ve Map.Entry
                val parts = name.split('.')
                load(name) ?: (parts.size - 1 downTo 1).firstNotNullOfOrNull { i ->
                    val outer = parts.take(i).joinToString(".")
                    (if (i == 1) classFor(outer) else load(outer))?.let { load(it.name + parts.drop(i).joinToString("") { p -> "$$p" }) }
                }
            }
        }
    }

    private fun hierarchy(c: Class<*>): List<Class<*>> {
        val out = LinkedHashSet<Class<*>>()
        fun add(x: Class<*>?) { if (x == null || !out.add(x)) return; add(x.superclass); x.interfaces.forEach(::add) }
        add(c); out.add(Any::class.java)
        return out.toList()
    }
    private fun open(c: Class<*>): Boolean = Modifier.isPublic(c.modifiers) && (c.declaringClass?.let(::open) ?: true)
    private val methods = HashMap<String, List<Method>>()
    private fun methodsOf(c: Class<*>, name: String): List<Method> = synchronized(methods) {
        methods.getOrPut("${c.name}#$name") {
            val all = hierarchy(c)
            val public = all.filter(::open).flatMap { t -> t.methods.filter { it.name == name && open(it.declaringClass) } }.distinct().sortedBy { it.isBridge }
            // Herkese açık olmayan sınıfın kendi metotları son çare.
            public.ifEmpty { all.flatMap { t -> runCatching { t.declaredMethods.filter { it.name == name } }.getOrDefault(emptyList()) }.onEach { m -> runCatching { m.isAccessible = true } } }
        }
    }

    /** 0 en uygun; null hiç uymaz. */
    private fun fit(v: Any?, p: Class<*>): Int? {
        if (v == null) return if (p.isPrimitive) null else if (p == Any::class.java) 2 else 1
        if (v is Fn) return if (p.isInterface) 1 else if (p == Any::class.java) 9 else null
        val c = v.javaClass
        if (p.isPrimitive) {
            if (box(p) == c) return 0
            val from = widening.indexOf(c); val to = widening.indexOf(box(p))
            if (v is Char) return if (to >= 2) to else null // char → int ve ötesi
            return if (from in 0 until to) to - from else null
        }
        if (!p.isInstance(v)) return null
        return if (p == c) 1 else if (p == Any::class.java) 9 else if (p.isInterface) 4 else 3
    }
    private fun score(args: List<Any?>, types: Array<Class<*>>): Int? { if (args.size != types.size) return null; var s = 0; for (i in args.indices) s += fit(args[i], types[i]) ?: return null; return s }
    private fun narrower(a: Array<Class<*>>, b: Array<Class<*>>) = a.size == b.size && !a.contentEquals(b) && a.indices.all { b[it].isAssignableFrom(a[it]) }

    /** Değerlere en uygun olanı ve ona göre hazırlanmış değerleri bulur. */
    private fun <M> choose(all: List<M>, types: (M) -> Array<Class<*>>, varargs: (M) -> Boolean, args: List<Any?>): Pair<M, Array<Any?>>? {
        var best: M? = null; var bestScore = Int.MAX_VALUE
        for (m in all) { val s = score(args, types(m)) ?: continue; if (s < bestScore || s == bestScore && narrower(types(m), types(best!!))) { best = m; bestScore = s } }
        best?.let { m -> return m to Array(args.size) { coerce(args[it], types(m)[it]) } }
        for (m in all.filter(varargs)) {
            val t = types(m); val fixed = t.size - 1; val item = t.last().componentType!!
            if (args.size < fixed || (0 until fixed).any { fit(args[it], t[it]) == null } || (fixed until args.size).any { fit(args[it], item) == null && !(item == Any::class.java) }) continue
            val rest = java.lang.reflect.Array.newInstance(item, args.size - fixed)
            for (i in fixed until args.size) java.lang.reflect.Array.set(rest, i - fixed, coerce(args[i], item))
            return m to Array(t.size) { if (it < fixed) coerce(args[it], t[it]) else rest }
        }
        return null
    }

    private fun call(target: Any?, name: String, args: List<Any?>): Any? {
        if (target is Pack) error("sınıf veya değişken bulunamadı: ${target.name}")
        if (target == null) throw NullPointerException("boş (null) değerde .$name() çağrıldı")
        val static = target is TypeName
        val c = if (target is TypeName) target.c else target.javaClass
        if (c.isArray && name == "clone") return java.lang.reflect.Array.getLength(target).let { n -> java.lang.reflect.Array.newInstance(c.componentType!!, n).also { System.arraycopy(target, 0, it, 0, n) } }
        val all = methodsOf(c, name).filter { !static || Modifier.isStatic(it.modifiers) }
        val (m, ready) = choose(all, { it.parameterTypes }, { it.isVarArgs }, args)
            ?: error(if (all.isEmpty()) "${c.simpleName} içinde $name() yok" else "${c.simpleName}.$name() bu değerlerle çağrılamaz: ${args.joinToString { kind(it) }}")
        return invoke { m.invoke(if (Modifier.isStatic(m.modifiers)) null else target, *ready) }
    }
    private fun <T> invoke(f: () -> T): T = try { f() } catch (e: InvocationTargetException) { throw e.targetException } catch (e: IllegalAccessException) { error("Android buna izin vermiyor") }

    private fun create(c: Class<*>, args: List<Any?>): Any {
        if (c.isInterface || Modifier.isAbstract(c.modifiers)) error("${c.simpleName} doğrudan oluşturulamaz")
        val (k, ready) = choose(c.constructors.toList(), Constructor<*>::getParameterTypes, Constructor<*>::isVarArgs, args) ?: error("${c.simpleName} bu değerlerle oluşturulamaz: ${args.joinToString { kind(it) }}")
        return invoke { k.newInstance(*ready) }
    }

    private fun field(target: Any?, name: String): Ref {
        if (target is Pack) return "${target.name}.$name".let { n -> load(n)?.let(::TypeName) ?: Pack(n) }.let { v -> Ref({ v }) { error("buraya değer atanamaz") } }
        if (target == null) throw NullPointerException("boş (null) değerin .$name alanı okunamaz")
        if (target is TypeName && name == "class") return Ref({ target.c }) { error("buraya değer atanamaz") }
        val c = if (target is TypeName) target.c else target.javaClass
        if (c.isArray && name == "length" && target !is TypeName) return Ref({ java.lang.reflect.Array.getLength(target) }) { error("dizinin boyu değişmez") }
        val f = hierarchy(c).filter(::open).firstNotNullOfOrNull { t -> t.declaredFields.firstOrNull { it.name == name && Modifier.isPublic(it.modifiers) && (target !is TypeName || Modifier.isStatic(it.modifiers)) } }
        if (f == null) {
            if (target is TypeName) load("${c.name}$$name")?.let { inner -> return Ref({ TypeName(inner) }) { error("buraya değer atanamaz") } }
            error("${c.simpleName} içinde $name yok")
        }
        val owner = if (target is TypeName) null else target
        return Ref({ invoke { f.get(owner) } }) { v -> if (Modifier.isFinal(f.modifiers)) error("$name değiştirilemez"); invoke { f.set(owner, coerce(v, f.type)) } }
    }

    /** Lambda veya isimsiz sınıf: arayüzün çağrıları [on] içine düşer. */
    private fun proxy(type: Class<*>, on: (Method, List<Any?>) -> Any?): Any = Proxy.newProxyInstance(type.classLoader ?: loader, arrayOf(type), InvocationHandler { self, m, raw ->
        val args = raw?.toList().orEmpty()
        when {
            m.declaringClass == Any::class.java && m.name == "hashCode" -> System.identityHashCode(self)
            m.declaringClass == Any::class.java && m.name == "equals" -> self === args[0]
            m.declaringClass == Any::class.java && m.name == "toString" && !(type == CharSequence::class.java) -> "${type.simpleName}@kod"
            else -> {
                fun result(v: Any?): Any? = if (m.returnType == Void.TYPE) null else if (v == null && m.returnType.isPrimitive) zero(m.returnType) else coerce(v, m.returnType)
                if (deadline.get() != null) result(on(m, args))
                // Kod bitmiş ya da başka bir iş parçacığındayız: hata uygulamayı kapatmamalı.
                else try { timed(LATE_MS) { result(on(m, args)) } } catch (e: Throwable) { late(describe(e)); result(null) }
            }
        }
    })

    private fun coerce(v: Any?, to: Class<*>, cast: Boolean = false): Any? {
        if (v == null) { if (to.isPrimitive) throw NullPointerException("boş (null) değer ${to.name} olamaz"); return null }
        if (v is TypeName || v is Pack) error("burada bir değer bekleniyordu")
        if (v is Fn) return if (to.isInterface) proxy(to) { m, a -> if (Modifier.isAbstract(m.modifiers)) v.call(a) else error("${m.name}() lambda üzerinde çağrılamaz") } else if (to.isInstance(v)) v else error("lambda ${to.simpleName} yerine kullanılamaz")
        val t = box(to)
        if (t.isInstance(v)) return v
        val n: Number? = if (v is Char) v.code else v as? Number
        if (n != null && (to.isPrimitive || cast || v is Int)) {
            val from = widening.indexOf(n.javaClass)
            if (!cast && from > 2 && from > widening.indexOf(t)) throw ClassCastException("${kind(v)} doğrudan ${to.simpleName} olmaz; başına (${to.simpleName}) yaz")
            when (t) {
                Int::class.javaObjectType -> return n.toInt()
                Long::class.javaObjectType -> return n.toLong()
                Double::class.javaObjectType -> return n.toDouble()
                Float::class.javaObjectType -> return n.toFloat()
                Short::class.javaObjectType -> return n.toInt().toShort()
                Byte::class.javaObjectType -> return n.toInt().toByte()
                Char::class.javaObjectType -> return n.toInt().toChar()
            }
        }
        throw ClassCastException("${kind(v)}, ${to.simpleName} olamaz")
    }

    private fun truth(v: Any?) = v as? Boolean ?: error("doğru/yanlış bekleniyordu, ${kind(v)} geldi")
    private fun num(v: Any?): Number = when (v) { is Char -> v.code; is Byte -> v.toInt(); is Short -> v.toInt(); is Number -> v; null -> throw NullPointerException("boş (null) değerle hesap yapılamaz"); else -> error("sayı bekleniyordu, ${kind(v)} geldi") }

    private fun binary(op: String, a: Any?, b: Any?): Any? {
        when (op) {
            "==" -> return same(a, b)
            "!=" -> return !same(a, b)
            "+" -> if (a is CharSequence || b is CharSequence) return "$a$b"
            "&", "|", "^" -> if (a is Boolean && b is Boolean) return when (op) { "&" -> a && b; "|" -> a || b; else -> a != b }
        }
        val x = num(a); val y = num(b)
        if (op == "<<" || op == ">>" || op == ">>>") {
            val by = y.toLong().toInt()
            return if (x is Long) when (op) { "<<" -> x shl by; ">>" -> x shr by; else -> x ushr by } else x.toInt().let { when (op) { "<<" -> it shl by; ">>" -> it shr by; else -> it ushr by } }
        }
        if (x is Double || y is Double || x is Float || y is Float) {
            val p = x.toDouble(); val q = y.toDouble()
            when (op) { "<" -> return p < q; ">" -> return p > q; "<=" -> return p <= q; ">=" -> return p >= q }
            if (x !is Double && y !is Double) { val f = x.toFloat(); val g = y.toFloat(); return when (op) { "+" -> f + g; "-" -> f - g; "*" -> f * g; "/" -> f / g; "%" -> f % g; else -> error("$op ondalıklı sayıyla kullanılamaz") } }
            return when (op) { "+" -> p + q; "-" -> p - q; "*" -> p * q; "/" -> p / q; "%" -> p % q; else -> error("$op ondalıklı sayıyla kullanılamaz") }
        }
        if (x is Long || y is Long) { val p = x.toLong(); val q = y.toLong(); return when (op) { "+" -> p + q; "-" -> p - q; "*" -> p * q; "/" -> p / q; "%" -> p % q; "<" -> p < q; ">" -> p > q; "<=" -> p <= q; ">=" -> p >= q; "&" -> p and q; "|" -> p or q; else -> p xor q } }
        if (x !is Int || y !is Int) error("${kind(x)} ile $op yapılamaz; metotlarını kullan")
        return when (op) { "+" -> x + y; "-" -> x - y; "*" -> x * y; "/" -> x / y; "%" -> x % y; "<" -> x < y; ">" -> x > y; "<=" -> x <= y; ">=" -> x >= y; "&" -> x and y; "|" -> x or y; else -> x xor y }
    }
    /** Java'dan tek fark: metinler içeriğine göre karşılaştırılır. */
    private fun same(a: Any?, b: Any?): Boolean = when {
        a is String && b is String || a is Boolean && b is Boolean -> a == b
        (a is Number || a is Char) && (b is Number || b is Char) && simple(a) && simple(b) -> { val x = num(a); val y = num(b); if (x is Double || y is Double || x is Float || y is Float) x.toDouble() == y.toDouble() else x.toLong() == y.toLong() }
        a is TypeName && b is TypeName -> a.c == b.c
        else -> a === b
    }
    private fun simple(v: Any) = v is Char || v.javaClass in widening

    // ---- Yazım çözümleme ----
    private enum class K { ID, NUM, STR, CHR, OP, END }
    private class Tok(val k: K, val s: String, val v: Any?, val line: Int, val at: Int)

    private class Lexer(private val s: String) {
        val tokens = ArrayList<Tok>()
        private var i = 0
        private var line = 1
        private fun bad(m: String): Nothing = throw Failure(line, IllegalStateException(m))
        init {
            while (true) {
                while (i < s.length && (s[i].isWhitespace() || s.startsWith("//", i) || s.startsWith("/*", i))) when {
                    s.startsWith("//", i) -> while (i < s.length && s[i] != '\n') i++
                    s.startsWith("/*", i) -> { val e = s.indexOf("*/", i + 2); if (e < 0) bad("/* kapanmamış"); line += s.substring(i, e).count { it == '\n' }; i = e + 2 }
                    else -> { if (s[i] == '\n') line++; i++ }
                }
                val start = i
                fun add(k: K, v: Any? = null) { tokens += Tok(k, s.substring(start, i), v, line, start) }
                if (i >= s.length) { add(K.END); break }
                val c = s[i]
                when {
                    c.isJavaIdentifierStart() -> { while (i < s.length && s[i].isJavaIdentifierPart()) i++; add(K.ID) }
                    c.isDigit() || c == '.' && s.getOrNull(i + 1)?.isDigit() == true -> { val v = number(); add(K.NUM, v) }
                    c == '"' -> { i++; val b = StringBuilder(); while (true) { if (i >= s.length || s[i] == '\n') bad("tırnak kapanmamış"); if (s[i] == '"') break; b.append(char()) }; i++; add(K.STR, b.toString()) }
                    c == '\'' -> { i++; if (i >= s.length) bad("tırnak kapanmamış"); val v = char(); if (s.getOrNull(i) != '\'') bad("tek tırnakta yalnız bir karakter olur"); i++; add(K.CHR, v) }
                    else -> { val op = ops.firstOrNull { s.startsWith(it, i) } ?: bad("anlaşılmayan karakter: $c"); i += op.length; add(K.OP) }
                }
            }
        }
        private fun char(): Char {
            val c = s[i++]
            if (c != '\\') return c
            return when (val e = s.getOrNull(i++) ?: bad("tırnak kapanmamış")) {
                'n' -> '\n'; 't' -> '\t'; 'r' -> '\r'; 'b' -> '\b'; '0' -> '\u0000'; '\\', '"', '\'' -> e
                'u' -> (s.drop(i).take(4).takeIf { it.length == 4 }?.toIntOrNull(16) ?: bad("\\u sonrasında 4 basamak olmalı")).toChar().also { i += 4 }
                else -> bad("bilinmeyen kaçış: \\$e")
            }
        }
        private fun number(): Any {
            val start = i
            for ((p, radix) in listOf("0x" to 16, "0b" to 2)) if (s.startsWith(p, i, ignoreCase = true)) {
                i += 2; val from = i
                while (i < s.length && (s[i] == '_' || s[i].digitToIntOrNull(radix) != null)) i++
                val d = s.substring(from, i).replace("_", "")
                if (s.getOrNull(i) in listOf('L', 'l')) { i++; return d.toULongOrNull(radix)?.toLong() ?: bad("sayı çok büyük") }
                return d.toUIntOrNull(radix)?.toInt() ?: bad("sayı hatalı ya da çok büyük")
            }
            while (i < s.length && (s[i].isDigit() || s[i] == '_' || s[i] == '.' && s.getOrNull(i + 1)?.isJavaIdentifierStart() != true || s[i] in "eE" || s[i] in "+-" && s[i - 1] in "eE")) i++
            val d = s.substring(start, i).replace("_", "")
            return when (s.getOrNull(i)) {
                'L', 'l' -> { i++; d.toLongOrNull() }
                'f', 'F' -> { i++; d.toFloatOrNull() }
                'd', 'D' -> { i++; d.toDoubleOrNull() }
                else -> if (d.any { it in ".eE" }) d.toDoubleOrNull() else if (d == "2147483648") Int.MIN_VALUE else d.toIntOrNull()
            } ?: bad("sayı hatalı ya da çok büyük: $d (long için sonuna L yaz)")
        }
    }

    private inner class Parser(private val t: List<Tok>) {
        private var p = 0
        private fun bad(m: String): Nothing = throw Failure(t[p].line, IllegalStateException(m))
        private fun isOp(s: String) = t[p].k == K.OP && t[p].s == s
        private fun isId(s: String) = t[p].k == K.ID && t[p].s == s
        private fun eat(s: String): Boolean = ((t[p].k == K.OP || t[p].k == K.ID) && t[p].s == s).also { if (it) p++ }
        private fun need(s: String) { if (!eat(s)) bad("\"$s\" bekleniyordu, ${if (t[p].k == K.END) "kod bitti" else "\"${t[p].s}\" geldi"}") }
        private fun id(): String { if (t[p].k != K.ID || t[p].s in reserved) bad("bir ad bekleniyordu"); return t[p++].s }
        private fun <T : Any> attempt(f: () -> T?): T? { val from = p; val r = try { f() } catch (_: Failure) { null }; if (r == null) p = from; return r }

        fun program(): List<St> { val out = ArrayList<St>(); while (t[p].k != K.END) statement()?.let { out += it }; return out }

        private fun qualified(): String { val b = StringBuilder(id()); while (isOp(".") && t[p + 1].k == K.ID && t[p + 1].s !in reserved) { p++; b.append('.').append(id()) }; return b.toString() }
        private fun generics() { if (!eat("<")) return; var depth = 1; while (depth > 0) { when { isOp("<") -> depth++; isOp(">") -> depth--; t[p].k == K.ID || isOp(",") || isOp(".") || isOp("?") || isOp("[") || isOp("]") || isOp("&") -> Unit; else -> bad("tür anlaşılmadı") }; p++ } }
        private fun dims(): Int { var n = 0; while (isOp("[") && t[p + 1].s == "]" && t[p + 1].k == K.OP) { p += 2; n++ }; return n }
        private fun type(): TypeRef { val n = if (t[p].k == K.ID && t[p].s in primitives) t[p++].s else qualified(); generics(); return TypeRef(n, dims()) }

        private fun block(): St { val line = t[p].line; need("{"); val list = ArrayList<St>(); while (!isOp("}")) { if (t[p].k == K.END) bad("\"}\" eksik"); statement()?.let { list += it } }; p++; return St(line) { e -> exec(list, Env(e, e.method)) } }
        private fun body(): St = statement() ?: St(t[p].line) { null }

        private fun params(): List<Pair<TypeRef?, String>> {
            need("("); val out = ArrayList<Pair<TypeRef?, String>>()
            while (!isOp(")")) { eat("final"); out += attempt { val ty = type(); (if (ty.name == "var") null else ty) to id() } ?: (null to id()); if (!eat(",")) break }
            need(")"); return out
        }
        private inner class Routine(val name: String, val params: List<Pair<TypeRef?, String>>, val body: St)
        private fun method(typed: Boolean): Routine? = attempt {
            while (t[p].s in modifiers) p++
            if (isOp("@")) { p += 2; while (t[p].s in modifiers) p++ }
            if (eat("void") || !typed) Unit else type()
            val n = id(); if (!isOp("(")) return@attempt null
            val ps = params()
            if (eat("throws")) do qualified() while (eat(","))
            if (!isOp("{")) null else n to ps
        }?.let { (n, ps) -> Routine(n, ps, block()) }

        private var declared = emptyList<String>()
        private fun declaration(end: Boolean = true): St? {
            val line = t[p].line
            val type = attempt { while (t[p].s in modifiers) p++; val ty = type(); if (t[p].k != K.ID || t[p].s in reserved || !(t[p + 1].k == K.OP && t[p + 1].s in setOf("=", ";", ",", "["))) null else ty } ?: return null
            val list = ArrayList<Triple<String, TypeRef?, Ex?>>()
            do {
                val n = id(); val extra = dims(); val ty = if (type.name == "var") null else if (extra == 0) type else TypeRef(type.name, type.dims + extra)
                list += Triple(n, ty, if (eat("=")) (if (isOp("{")) arrayValue(ty ?: bad("dizinin türü yazılmalı")) else expression()) else null)
            } while (eat(","))
            if (end) need(";")
            declared = list.map { it.first }
            return St(line) { e ->
                for ((n, ty, init) in list) { val c = ty?.resolve(); val v = init?.get(e); if (v is TypeName || v is Pack) error("sınıf veya değişken bulunamadı"); e.vars[n] = Cell(if (init == null) c?.takeIf { it.isPrimitive }?.let(::zero) else if (c == null) v else coerce(v, c), c) }
                null
            }
        }
        private fun arrayValue(ty: TypeRef): Ex {
            need("{"); if (ty.dims == 0) bad("dizi türü bekleniyordu")
            val item = TypeRef(ty.name, ty.dims - 1); val list = ArrayList<Ex>()
            while (!isOp("}")) { list += if (isOp("{")) arrayValue(item) else expression(); if (!eat(",")) break }
            need("}")
            return ex { e -> val c = item.resolve(); java.lang.reflect.Array.newInstance(c, list.size).also { a -> list.forEachIndexed { i, x -> java.lang.reflect.Array.set(a, i, coerce(x.get(e), c)) } } }
        }

        private fun statement(): St? {
            val tok = t[p]; val line = tok.line
            if (eat(";")) return null
            if (isOp("{")) return block()
            if (tok.k == K.ID) when (tok.s) {
                "import" -> { p++; eat("static"); val n = qualified(); if (eat(".")) { need("*"); packages.add(0, n) } else imports[n.substringAfterLast('.')] = n; need(";"); return null }
                "package" -> { p++; qualified(); need(";"); return null }
                "class", "interface", "enum", "abstract" -> bad("sınıf tanımlamak desteklenmiyor; metot veya lambda kullan")
                "if" -> { p++; need("("); val c = expression(); need(")"); val a = body(); val b = if (eat("else")) body() else null; return St(line) { e -> if (truth(c.get(e))) a.run(Env(e, e.method)) else b?.run(Env(e, e.method)) } }
                "while" -> { p++; need("("); val c = expression(); need(")"); val b = body(); return St(line) { e -> loop({ truth(c.get(e)) }, { b.run(Env(e, e.method)) }) {} } }
                "do" -> { p++; val b = body(); need("while"); need("("); val c = expression(); need(")"); need(";"); return St(line) { e -> var first = true; loop({ (first || truth(c.get(e))).also { first = false } }, { b.run(Env(e, e.method)) }) {} } }
                "for" -> return forLoop(line)
                "switch" -> return switch(line)
                "try" -> return tryCatch(line)
                "synchronized" -> { p++; need("("); val x = expression(); need(")"); val b = block(); return St(line) { e -> synchronized(x.get(e) ?: throw NullPointerException()) { b.run(e) } } }
                "return" -> { p++; val x = if (isOp(";")) null else expression(); need(";"); return St(line) { e -> Return(x?.get(e).also { if (it is TypeName || it is Pack) error("sınıf veya değişken bulunamadı") }) } }
                "throw" -> { p++; val x = expression(); need(";"); return St(line) { e -> throw (x.get(e) as? Throwable ?: error("throw yalnız istisna fırlatır")) } }
                "break" -> { p++; need(";"); return St(line) { Break } }
                "continue" -> { p++; need(";"); return St(line) { Continue } }
            }
            declaration()?.let { return it }
            // Metot tanımı: int topla(int a, int b) { … } veya türsüz topla(a, b) { … }. Tanımlandığı yerden bağımsız çağrılabilir.
            (method(true) ?: method(false))?.let { m -> val f = Fn(m.params, m.body, root); defined.getOrPut(m.name) { ArrayList() }.let { l -> l.removeAll { it.params.size == m.params.size }; l += f }; return null }
            val x = expression(); need(";")
            return St(line) { e -> x.get(e).let { if (it is Pack) error("sınıf veya değişken bulunamadı: ${it.name}") }; null }
        }

        private inline fun loop(test: () -> Boolean, run: () -> Any?, step: () -> Unit): Any? {
            while (test()) { tick(); val r = run(); if (r === Break) return null; if (r is Return) return r; step() }
            return null
        }
        private fun forLoop(line: Int): St {
            p++; need("(")
            attempt { eat("final"); val ty = type(); val n = id(); if (eat(":")) ty to n else null }?.let { (ty, n) ->
                val list = expression(); need(")"); val b = body()
                return St(line) { e ->
                    val c = if (ty.name == "var") null else ty.resolve()
                    val v = list.get(e) ?: throw NullPointerException("boş (null) liste gezilemez")
                    val it = if (v.javaClass.isArray) (0 until java.lang.reflect.Array.getLength(v)).asSequence().map { i -> java.lang.reflect.Array.get(v, i) }.iterator() else (v as? Iterable<*> ?: error("${kind(v)} gezilemez")).iterator()
                    loop({ it.hasNext() }, { val inner = Env(e, e.method); val x = it.next(); inner.vars[n] = Cell(if (c == null) x else coerce(x, c), c); b.run(inner) }) {}
                }
            }
            val init: List<St> = if (isOp(";")) emptyList() else declaration(end = false)?.let(::listOf) ?: exprs()
            need(";"); val c = if (isOp(";")) null else expression(); need(";")
            val step = if (isOp(")")) emptyList() else exprs(); need(")"); val b = body()
            return St(line) { e -> val outer = Env(e, e.method); init.forEach { it.run(outer) }; loop({ c == null || truth(c.get(outer)) }, { b.run(Env(outer, e.method)) }) { step.forEach { it.run(outer) } } }
        }
        private fun exprs(): List<St> { val out = ArrayList<St>(); do { val l = t[p].line; val x = expression(); out += St(l) { x.get(it); null } } while (eat(",")); return out }

        private fun switch(line: Int): St {
            p++; need("("); val x = expression(); need(")"); need("{")
            // Boş etiket listesi: default.
            val parts = ArrayList<Pair<List<Ex>, List<St>>>()
            while (!eat("}")) {
                val labels = ArrayList<Ex>()
                if (!eat("default")) { need("case"); do { val n = t[p]; labels += if (n.k == K.ID && t[p + 1].s in setOf(":", ",", "->")) { p++; ex { e -> e.find(n.s)?.value ?: EnumName(n.s) } } else ternary() } while (eat(",")) }
                val list = ArrayList<St>()
                if (eat("->")) { list += body(); list += St(line) { Break } } else { need(":"); while (!isId("case") && !isId("default") && !isOp("}")) statement()?.let { list += it } }
                parts += labels to list
            }
            return St(line) { e ->
                val v = x.get(e); val inner = Env(e, e.method)
                fun hit(l: Any?) = if (l is EnumName) (v as? Enum<*>)?.name == l.name else same(v, l)
                var i = parts.indexOfFirst { part -> part.first.any { hit(it.get(e)) } }; if (i < 0) i = parts.indexOfFirst { it.first.isEmpty() }
                var out: Any? = null
                while (i in parts.indices) { out = exec(parts[i].second, inner); if (out != null) break; i++ }
                if (out === Break) null else out
            }
        }

        private fun tryCatch(line: Int): St {
            p++
            val res = ArrayList<St>(); val resNames = ArrayList<String>()
            if (eat("(")) { while (!isOp(")")) { res += declaration(end = false) ?: bad("try içinde değişken bekleniyordu"); resNames += declared; if (!eat(";")) break }; need(")") }
            val b = block()
            val catches = ArrayList<Triple<List<TypeRef>, String, St>>()
            while (eat("catch")) { need("("); eat("final"); val types = ArrayList<TypeRef>(); do types += type() while (eat("|")); val n = id(); need(")"); catches += Triple(types, n, block()) }
            val last = if (eat("finally")) block() else null
            return St(line) { e ->
                var out: Any? = null; var fail: Throwable? = null
                try {
                    val inner = Env(e, e.method)
                    try { res.forEach { it.run(inner) }; out = b.run(inner) } finally { resNames.reversed().forEach { n -> (inner.vars[n]?.value as? AutoCloseable)?.close() } }
                } catch (x: Stopped) { throw x } catch (x: StackOverflowError) { throw x } catch (x: Throwable) {
                    val real = generateSequence(x) { if (it is Failure) it.cause else null }.last()
                    val c = catches.firstOrNull { k -> k.first.any { it.resolve().isInstance(real) } }
                    if (c == null) fail = x else try { out = c.third.run(Env(e, e.method).also { it.vars[c.second] = Cell(real, null) }) } catch (y: Stopped) { throw y } catch (y: Throwable) { fail = y }
                }
                val end = last?.run(e)
                if (end == null) fail?.let { throw it }
                end ?: out
            }
        }

        // ---- İfadeler ----
        /** ">>" ve ">>=" sözcüklere ayrılmaz; yoksa List<List<X>> okunamaz. */
        private fun op(): Pair<String, Int>? {
            if (t[p].k != K.OP) return null
            var s = t[p].s; var n = 1
            if (s == ">") while (n < 4 && t[p + n].k == K.OP && t[p + n].at == t[p].at + s.length && t[p + n].s in setOf(">", ">=") && (s + t[p + n].s).length <= 4) { s += t[p + n].s; n++; if (s.endsWith("=")) break }
            return s to n
        }
        fun expression(): Ex {
            lambda()?.let { return it }
            val left = ternary()
            val (o, n) = op() ?: return left
            if (o == "=") {
                p += n; val right = expression()
                return ex { e -> val r = left.ref(e); val v = right.get(e); if (v is TypeName || v is Pack) error("sınıf veya değişken bulunamadı"); r.set(v); v }
            }
            if (o !in assigns) return left
            p += n; val right = expression(); val by = o.dropLast(1)
            return ex { e -> val r = left.ref(e); val old = r.get(); val v = binary(by, old, right.get(e)); (if (old is Number || old is Char) coerce(v, old.javaClass, cast = true) else v).also(r.set) }
        }
        private fun lambda(): Ex? {
            if (!(t[p].k == K.ID && t[p + 1].s == "->" || isOp("("))) return null
            val ps = attempt { val l = if (isOp("(")) params() else listOf(null to id()); if (eat("->")) l else null } ?: return null
            val b = if (isOp("{")) block() else { val line = t[p].line; val x = expression(); St(line) { e -> Return(x.get(e)) } }
            return ex { e -> Fn(ps, b, e) }
        }
        private fun ternary(): Ex {
            val c = binaryFrom(0); if (!eat("?")) return c
            val a = lambda() ?: ternary(); need(":"); val b = lambda() ?: ternary()
            return ex { e -> if (truth(c.get(e))) a.get(e) else b.get(e) }
        }
        private fun binaryFrom(level: Int): Ex {
            if (level == levels.size) return unary()
            var left = binaryFrom(level + 1)
            while (true) {
                if (level == INSTANCE && isId("instanceof")) {
                    p++; val ty = type(); val l = left; val n = if (t[p].k == K.ID && t[p].s !in reserved) id() else null
                    left = ex { e -> val v = l.get(e); val c = ty.resolve(); (v != null && box(c).isInstance(v)).also { if (it && n != null) e.vars[n] = Cell(v, c) } }
                    continue
                }
                val (o, n) = op() ?: return left
                if (o !in levels[level]) return left
                p += n; val l = left; val r = binaryFrom(level + 1)
                left = when (o) { "&&" -> ex { e -> truth(l.get(e)) && truth(r.get(e)) }; "||" -> ex { e -> truth(l.get(e)) || truth(r.get(e)) }; else -> ex { e -> binary(o, l.get(e), r.get(e)) } }
            }
        }
        private fun unary(): Ex {
            for (o in listOf("++", "--")) if (eat(o)) { val x = unary(); return ex { e -> val r = x.ref(e); step(r, o).second } }
            if (eat("-")) { val x = unary(); return ex { e -> when (val v = num(x.get(e))) { is Int -> -v; is Long -> -v; is Float -> -v; is Double -> -v; else -> error("sayı bekleniyordu") } } }
            if (eat("+")) { val x = unary(); return ex { e -> num(x.get(e)) } }
            if (eat("!")) { val x = unary(); return ex { e -> !truth(x.get(e)) } }
            if (eat("~")) { val x = unary(); return ex { e -> when (val v = num(x.get(e))) { is Int -> v.inv(); is Long -> v.inv(); else -> error("~ yalnız tam sayıyla kullanılır") } } }
            if (isOp("(")) attempt {
                p++; val ty = type(); need(")")
                val simple = ty.name in primitives
                if (simple && ty.dims == 0 || t[p].k in setOf(K.ID, K.NUM, K.STR, K.CHR) && !isId("instanceof") || isOp("(") && t[p - 2].s != ")" || isOp("!") || isOp("~")) ty else null
            }?.let { ty -> val x = lambda() ?: unary(); return ex { e -> val c = ty.resolve(); coerce(x.get(e), c, cast = c.isPrimitive) } }
            return postfix(primary())
        }
        private fun step(r: Ref, o: String): Pair<Any?, Any?> { val old = r.get(); val v = coerce(binary(o.take(1), old, 1), old!!.javaClass, cast = true); r.set(v); return old to v }
        private fun args(): List<Ex> { need("("); val out = ArrayList<Ex>(); while (!isOp(")")) { out += expression(); if (!eat(",")) break }; need(")"); return out }
        private fun values(list: List<Ex>, e: Env) = list.map { x -> x.get(e).also { if (it is Pack) error("sınıf veya değişken bulunamadı: ${it.name}"); if (it is TypeName) error("burada bir değer bekleniyordu: ${it.c.simpleName}") } }

        private fun postfix(first: Ex): Ex {
            var x = first
            while (true) {
                val on = x
                if (eat(".")) {
                    if (isOp("<")) generics()
                    val n = if (eat("class")) "class" else id()
                    x = if (isOp("(")) { val a = args(); ex { e -> tick(); call(on.get(e), n, values(a, e)) } } else place { e -> field(on.get(e), n) }
                } else if (eat("[")) {
                    val i = expression(); need("]")
                    x = place { e ->
                        val a = on.get(e) ?: throw NullPointerException("boş (null) dizi"); val k = num(i.get(e)).toInt(); if (!a.javaClass.isArray) error("${kind(a)} dizi değil")
                        val size = java.lang.reflect.Array.getLength(a); if (k !in 0 until size) throw ArrayIndexOutOfBoundsException("dizide $size öğe var, $k. sıra istendi")
                        Ref({ java.lang.reflect.Array.get(a, k) }) { v -> java.lang.reflect.Array.set(a, k, coerce(v, a.javaClass.componentType!!)) }
                    }
                } else if (isOp("++") || isOp("--")) { val o = t[p++].s; x = ex { e -> step(on.ref(e), o).first } }
                else if (isOp("::")) bad("metot başvurusu (::) desteklenmiyor; lambda kullan")
                else return x
            }
        }

        private fun primary(): Ex {
            val tok = t[p]
            when (tok.k) {
                K.NUM, K.STR, K.CHR -> { p++; return ex { tok.v } }
                K.OP -> { if (eat("(")) { val x = expression(); need(")"); return x }; bad("\"${tok.s}\" burada beklenmiyordu") }
                K.END -> bad("kod yarım kaldı")
                K.ID -> Unit
            }
            when (tok.s) {
                "true" -> { p++; return ex { true } }
                "false" -> { p++; return ex { false } }
                "null" -> { p++; return ex { null } }
                "new" -> return creation()
            }
            if (tok.s in primitives) { val ty = type(); return ex { TypeName(ty.resolve()) } }
            val n = id()
            if (isOp("(")) {
                val a = args()
                return ex { e ->
                    tick(); val v = values(a, e)
                    val own = defined[n]; val value = e.find(n)?.value
                    if (own != null) (own.firstOrNull { it.params.size == v.size } ?: error("$n() ${own[0].params.size} değer ister")).call(v)
                    else if (value is Fn) value.call(v)
                    else (functions[n] ?: error("$n() tanımlı değil"))(v)
                }
            }
            return place { e ->
                val cell = e.find(n)
                if (cell != null) Ref({ cell.value }) { v -> cell.value = if (cell.type == null) v else coerce(v, cell.type) }
                else Ref({ if (names.containsKey(n)) names[n] else classFor(n)?.let(::TypeName) ?: Pack(n) }) { v -> e.method.vars[n] = Cell(v, null) }
            }
        }

        private fun creation(): Ex {
            p++
            val n = if (t[p].s in primitives) t[p++].s else qualified(); generics()
            if (isOp("[")) {
                val sizes = ArrayList<Ex>(); var open = 0
                while (eat("[")) if (eat("]")) open++ else { sizes += expression(); need("]") }
                if (sizes.isEmpty()) return arrayValue(TypeRef(n, open))
                val item = TypeRef(n, open)
                return ex { e -> java.lang.reflect.Array.newInstance(item.resolve(), *sizes.map { num(it.get(e)).toInt() }.toIntArray()) }
            }
            val ty = TypeRef(n, 0); val a = args()
            if (!isOp("{")) return ex { e -> create(ty.resolve(), values(a, e)) }
            p++
            val methods = ArrayList<Routine>(); val fields = ArrayList<St>()
            while (!eat("}")) { if (t[p].k == K.END) bad("\"}\" eksik"); val m = method(true); if (m != null) methods += m else { while (t[p].s in modifiers) p++; fields += declaration() ?: bad("isimsiz sınıfta yalnız metot ve alan olur") } }
            return ex { e ->
                val c = ty.resolve(); if (!c.isInterface) error("${c.simpleName} bir arayüz değil; telefonda ondan yeni sınıf türetilemez")
                val own = Env(e, e.method); fields.forEach { it.run(own) }
                val table = methods.map { it.name to Fn(it.params, it.body, own) }
                proxy(c) { m, v -> (table.firstOrNull { it.first == m.name && it.second.params.size == v.size } ?: error("${m.name}() yazılmamış")).second.call(v) }
            }
        }
    }
    private val defined = HashMap<String, MutableList<Fn>>()
    /** Metotların gördüğü ortak değişkenler. */
    private val root = Env(null)

    companion object {
        private const val LATE_MS = 5_000L
        private const val INSTANCE = 6
        private val levels = listOf(setOf("||"), setOf("&&"), setOf("|"), setOf("^"), setOf("&"), setOf("==", "!="), setOf("<", ">", "<=", ">="), setOf("<<", ">>", ">>>"), setOf("+", "-"), setOf("*", "/", "%"))
        private val assigns = setOf("+=", "-=", "*=", "/=", "%=", "&=", "|=", "^=", "<<=", ">>=", ">>>=")
        private val ops = listOf("<<=", "...", "->", "::", "++", "--", "&&", "||", "==", "!=", "<=", ">=", "+=", "-=", "*=", "/=", "%=", "&=", "|=", "^=", "<<") + "+-*/%=<>!~&|^?:;,.(){}[]@".map { it.toString() }
        private val modifiers = setOf("public", "private", "protected", "static", "final")
        private val reserved = setOf("if", "else", "while", "do", "for", "switch", "case", "default", "try", "catch", "finally", "return", "throw", "throws", "break", "continue", "new", "class", "import", "instanceof", "true", "false", "null")
        private val primitives: Map<String, Class<*>> = listOf(Int::class, Long::class, Double::class, Float::class, Boolean::class, Char::class, Short::class, Byte::class).associate { it.javaPrimitiveType!!.name to it.javaPrimitiveType!! } + ("void" to Void.TYPE)
        private val boxes: Map<Class<*>, Class<*>> = listOf(Int::class, Long::class, Double::class, Float::class, Boolean::class, Char::class, Short::class, Byte::class).associate { it.javaPrimitiveType!! to it.javaObjectType }
        private val widening: List<Class<*>> = listOf(Byte::class, Short::class, Int::class, Long::class, Float::class, Double::class).map { it.javaObjectType }
        private fun box(c: Class<*>): Class<*> = boxes[c] ?: c
        private fun zero(c: Class<*>): Any = when (c) { Boolean::class.javaPrimitiveType -> false; Char::class.javaPrimitiveType -> '\u0000'; Long::class.javaPrimitiveType -> 0L; Double::class.javaPrimitiveType -> 0.0; Float::class.javaPrimitiveType -> 0f; Short::class.javaPrimitiveType -> 0.toShort(); Byte::class.javaPrimitiveType -> 0.toByte(); else -> 0 }
        private fun kind(v: Any?) = when (v) { null -> "null"; is TypeName -> v.c.simpleName; is Pack -> v.name; is Int -> "int"; is Char -> "char"; else -> v.javaClass.simpleName.ifEmpty { v.javaClass.name } }
        private fun describe(e: Throwable): String = when (e) { is Failure, is Stopped, is IllegalStateException -> e.message ?: e.javaClass.simpleName; else -> e.javaClass.simpleName + (e.message?.let { ": $it" } ?: "") }

        /** Sonucun değişkene yazılacak hâli: liste ve sözlükler JSON olur. */
        fun text(v: Any?): String = when (v) { null -> ""; is Map<*, *>, is Iterable<*> -> json(v, 0).toString(); else -> if (v.javaClass.isArray) json(v, 0).toString() else v.toString() }
        private fun json(v: Any?, depth: Int): JsonElement = when {
            v == null -> JsonNull
            depth > 20 -> JsonPrimitive("…")
            v is Boolean -> JsonPrimitive(v)
            v is Double && !v.isFinite() || v is Float && !v.isFinite() -> JsonPrimitive(v.toString())
            v is Number -> JsonPrimitive(v)
            v is Map<*, *> -> JsonObject(v.entries.associate { it.key.toString() to json(it.value, depth + 1) })
            v is Iterable<*> && v !is java.nio.file.Path -> JsonArray(v.map { json(it, depth + 1) })
            v.javaClass.isArray -> JsonArray(List(java.lang.reflect.Array.getLength(v)) { json(java.lang.reflect.Array.get(v, it), depth + 1) })
            else -> JsonPrimitive(v.toString())
        }
    }
}
