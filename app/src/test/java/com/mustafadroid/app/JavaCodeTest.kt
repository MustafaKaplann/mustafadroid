package com.mustafadroid.app

import com.mustafadroid.app.core.JavaCode
import org.junit.Assert.*
import org.junit.Test

class JavaCodeTest {
    private fun run(code: String, ms: Long = 5000, names: Map<String, Any?> = emptyMap(), functions: Map<String, (List<Any?>) -> Any?> = emptyMap()) = JavaCode(names, functions).run(code, ms)
    private fun text(code: String) = JavaCode.text(run(code))
    private fun fails(code: String, part: String) { val e = assertThrows(JavaCode.Failure::class.java) { run(code) }; assertTrue("${e.message}", e.message!!.contains(part)) }

    @Test fun arithmeticFollowsJava() {
        for ((code, expected) in listOf<Pair<String, Any?>>("7/2" to 3, "7/2.0" to 3.5, "7%3" to 1, "-7/2" to -3, "1+2*3" to 7, "(1+2)*3" to 9, "2147483647+1" to Int.MIN_VALUE, "2147483647L+1" to 2147483648L, "-2147483648" to Int.MIN_VALUE,
            "1<<3" to 8, "-8>>1" to -4, "-1>>>28" to 15, "5&3|8" to 9, "6^3" to 5, "~5" to -6, "'a'+1" to 98, "(char)('a'+1)" to 'b', "(int)3.9" to 3, "(long)5" to 5L, "0xFF" to 255, "0b101" to 5, "1_000" to 1000, "1.5f*2" to 3f, "1e3" to 1000.0,
            "\"a\"+1+2" to "a12", "1+2+\"a\"" to "3a", "\"x\"+null" to "xnull", "1==1.0" to true, "1<2&&3>=3" to true, "!true||false" to false, "3>2?\"e\":\"h\"" to "e", "\"ab\"==\"a\"+\"b\"" to true, "(3)-1" to 2, "0xFFFFFFFF" to -1, "10-3-2" to 5))
            assertEquals(code, expected, run("return $code;"))
        fails("return 1/0;", "ArithmeticException")
    }

    @Test fun statementsAndMethods() {
        assertEquals(55, run("int t=0; for(int i=1;i<=10;i++) t+=i; return t;"))
        assertEquals(12, run("int t=0,i=0; while(true){ i++; if(i%2==1) continue; if(i>6) break; t+=i; } return t;"))
        assertEquals(1, run("int i=0; do { i++; } while(false); return i;"))
        assertEquals(120, run("int f(int n){ return n<=1 ? 1 : n*f(n-1); } return f(5);"))
        assertEquals("ab", run("ekle(a, b) { return a + b; } return ekle(\"a\", \"b\");"))
        assertEquals(3, run("sayac = 0; public static void artir() { sayac++; } artir(); artir(); artir(); return sayac;"))
        assertEquals(5, run("if (true) { x = 5; } return x;"))
        assertEquals("iki", run("int n=2; String s; switch(n){ case 1: s=\"bir\"; break; case 2: s=\"iki\"; break; default: s=\"?\"; } return s;"))
        assertEquals(6, run("int t=0; switch(2){ case 1: t+=1; case 2: t+=2; case 3: t+=4; } return t;"))
        assertEquals("b", run("switch(\"y\"){ case \"x\" -> { return \"a\"; } case \"y\", \"z\" -> { return \"b\"; } default -> { return \"c\"; } }"))
        assertEquals(4, run("int x = 1; x += 3.7; return x;")); assertEquals("1 2", run("int i=1; return i++ + \" \" + i;")); assertEquals(null, run("// boş\n/* da */;"))
    }

    @Test fun arraysCollectionsAndGenerics() {
        assertEquals("[3,1,2]", text("int[] a = {3,1,2}; return a;")); assertEquals("[1,2,3]", text("int[] a = new int[]{3,1,2}; Arrays.sort(a); return a;"))
        assertEquals(6, run("int[][] m = new int[2][3]; m[1][2] = 6; return m[1][2] * (m.length - 1);")); assertEquals(3, run("int[] a={1,2}; int i=0; a[i++] += 2; return a[0] * i;"))
        assertEquals("{\"a\":[1,2],\"b\":[]}", text("Map<String, List<Integer>> m = new TreeMap<>(); m.put(\"a\", Arrays.asList(1, 2)); m.put(\"b\", new ArrayList<List<Integer>>()); return m;"))
        assertEquals("a=1;b=2;", run("Map<String,Integer> m = new LinkedHashMap<String,Integer>(); m.put(\"a\",1); m.put(\"b\",2); StringBuilder s = new StringBuilder(); for (Map.Entry<String,Integer> e : m.entrySet()) s.append(e.getKey()).append('=').append(e.getValue()).append(';'); return s.toString();"))
        assertEquals("[2]", text("List<Integer> l = new ArrayList<>(); l.add(1); l.add(2); l.remove(0); return l;"))
        assertEquals("05-a", run("return String.format(\"%02d-%s\", 5, \"a\");")); assertEquals(3, run("return Math.max(1, 3);")); assertEquals(3.0, run("return Math.max(1.5, 3);"))
        assertEquals("java.lang.String", run("return String.class.getName();")); assertEquals(true, run("Object o = \"a\"; return o instanceof String && !(o instanceof Integer);"))
    }

    @Test fun lambdasInterfacesAndExceptions() {
        assertEquals("[\"ccc\",\"bb\",\"a\"]", text("List<String> l = new ArrayList<>(Arrays.asList(\"a\",\"ccc\",\"bb\")); Collections.sort(l, (x, y) -> y.length() - x.length()); return l;"))
        assertEquals("[4,6]", text("import java.util.stream.*; return Arrays.asList(1,2,3).stream().filter(x -> x > 1).map(x -> { return x * 2; }).collect(Collectors.toList());"))
        assertEquals(7, run("int[] n = {0}; Runnable r = new Runnable() { @Override public void run() { n[0] = 7; } }; r.run(); return n[0];"))
        assertEquals("yakalandı hepsi", run("String s=\"\"; try { Integer.parseInt(\"x\"); } catch (NullPointerException e) { s=\"yanlış\"; } catch (NumberFormatException | ArithmeticException e) { s=\"yakalandı\"; } finally { s+=\" hepsi\"; } return s;"))
        assertEquals("dur", run("try { throw new IllegalStateException(\"dur\"); } catch (Exception e) { return e.getMessage(); }"))
        assertEquals("abc", run("try (StringReader r = new StringReader(\"abc\"); BufferedReader b = new BufferedReader(r)) { return b.readLine(); }"))
    }

    @Test fun errorsNameTheLine() {
        fails("int a = 1;\nString s = null;\ns.length();", "satır 3"); fails("int a = ;", "satır 1"); fails("int x = 2.5;", "(int)"); fails("yokBoyle();", "tanımlı değil")
        fails("return Yok.deger();", "bulunamadı: Yok"); fails("class A { }", "desteklenmiyor"); fails("int a = 1", "\";\""); fails("\"a\".olmayan();", "olmayan() yok"); fails("new Thread() { public void run() {} };", "arayüz değil")
    }

    @Test fun endlessCodeStopsAndCannotCatchIt() {
        for (code in listOf("while(true);", "for(;;){}", "while(true) { try { while(true) {} } catch (Throwable t) {} }")) assertTrue(assertThrows(JavaCode.Stopped::class.java) { run(code, 200) }.message!!.contains("süre"))
        assertThrows(JavaCode.Stopped::class.java) { run("int f(int n){ return f(n+1); } return f(0);") }
    }

    @Test fun bindingsAndLateCallbacks() {
        val seen = ArrayList<Any?>()
        assertEquals("Ali!", run("yaz(ad); return ad + \"!\";", names = mapOf("ad" to "Ali"), functions = mapOf("yaz" to { a -> seen += a[0]; null }))); assertEquals(listOf<Any?>("Ali"), seen)
        val late = ArrayList<String>()
        // Kod bittikten sonra gelen çağrıdaki hata dışarı sızmaz.
        val r = JavaCode(late = { late += it }).run("return (Runnable) () -> { int x = 1 / 0; };", 1000) as Any
        assertEquals("{}", JavaCode.text(emptyMap<String, String>())); assertTrue(r !is Runnable || runCatching { r.run() }.isSuccess && late.single().contains("ArithmeticException"))
        val made = JavaCode(late = { late += it }).run("Runnable r = () -> { int x = 1 / 0; }; return r;", 1000) as Runnable
        late.clear(); made.run(); assertEquals(1, late.size)
    }
}
