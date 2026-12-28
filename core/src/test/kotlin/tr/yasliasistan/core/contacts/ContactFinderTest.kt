package tr.yasliasistan.core.contacts

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** G-36: permission path, the sentences after a lookup, the answer to "which one?", and speed. */
class ContactFinderTest {

    private val ayseOrnek = ContactName("1", "Ayşe Örnek")
    private val ayseDeneme = ContactName("2", "Ayşe Deneme")
    private val mehmetTest = ContactName("3", "Mehmet Test")
    private val book = ContactBook.of(listOf(ayseOrnek, ayseDeneme, mehmetTest))

    private class FakeAccess(var granted: Boolean, val book: ContactBook) : ContactAccess {
        var bookCalls = 0
        override fun isGranted() = granted
        override fun book(): ContactBook = book.also { bookCalls++ }
    }

    @Test
    fun withoutPermissionTheBookIsNeverRead() {
        val access = FakeAccess(granted = false, book = book)
        val lookup = ContactFinder(access).find("Mehmet'i ara")
        assertEquals(ContactLookup.NoPermission, lookup)
        assertEquals(0, access.bookCalls)
    }

    @Test
    fun permissionGrantedLaterIsSeenAtOnce() {
        val access = FakeAccess(granted = false, book = book)
        val finder = ContactFinder(access)
        assertEquals(ContactLookup.NoPermission, finder.find("Mehmet'i ara"))
        access.granted = true
        assertEquals(ContactLookup.Matched(ContactMatch.One(mehmetTest, exact = true)), finder.find("Mehmet'i ara"))
    }

    @Test
    fun oneSeveralNoneAndTooMany() {
        val finder = ContactFinder(FakeAccess(true, book))
        fun match(f: ContactFinder, said: String) = (f.find(said) as ContactLookup.Matched).match
        assertEquals(mehmetTest, (match(finder, "mehmete mesaj yaz") as ContactMatch.One).contact)
        assertEquals(listOf(ayseOrnek, ayseDeneme), (match(finder, "Ayşe'yi ara") as ContactMatch.Several).options)
        assertEquals(ContactMatch.None, match(finder, "Gülsüm'ü ara"))
        val many = ContactBook.of((1..4).map { ContactName("a$it", "Ali Soyad$it") })
        assertEquals(4, (match(ContactFinder(FakeAccess(true, many)), "Ali") as ContactMatch.TooMany).count)
    }

    @Test
    fun answerToWhichOne() {
        val options = listOf(ayseOrnek, ayseDeneme)
        assertEquals(ContactChoice.Result.Picked(ayseDeneme), ContactChoice.resolve("ikincisi", options))
        assertEquals(ContactChoice.Result.Picked(ayseOrnek), ContactChoice.resolve("ilkini", options))
        assertEquals(ContactChoice.Result.Picked(ayseDeneme), ContactChoice.resolve("sonuncusu", options))
        assertEquals(ContactChoice.Result.Picked(ayseDeneme), ContactChoice.resolve("Deneme olanı", options))
        assertEquals(ContactChoice.Result.Picked(ayseOrnek), ContactChoice.resolve("ayşe örneği ara", options))
        assertEquals(ContactChoice.Result.Rejected, ContactChoice.resolve("hayır vazgeç", options))
        assertEquals(ContactChoice.Result.NotAnAnswer, ContactChoice.resolve("Ayşe", options))
        assertEquals(ContactChoice.Result.NotAnAnswer, ContactChoice.resolve("üçüncü", options))
    }

    /** NFG-23 / brief: matching stays in milliseconds even with a 2000-person address book. */
    @Test
    fun largeAddressBookIsFast() {
        val first = listOf("Ayşe", "Fatma", "Emine", "Hatice", "Zeynep", "Elif", "Mehmet", "Mustafa", "Ahmet", "Ali",
            "Hüseyin", "Hasan", "İbrahim", "Murat", "Ömer", "Yusuf", "Selin", "Gülsüm", "Burak", "Emre")
        val last = (1..100).map { "Soyad${'A' + it % 26}${it}x" }
        val contacts = (0 until 2000).map { i -> ContactName("c$i", first[i % first.size] + " " + last[i / first.size]) } +
            ContactName("special", "Kızım")
        val buildStart = System.nanoTime()
        val big = ContactBook.of(contacts)
        val buildMs = (System.nanoTime() - buildStart) / 1_000_000.0
        val queries = listOf("kızıma mesaj yaz", "Ayşe'yi ara", "mehmet soyadb1x'i ara", "hüsein'i ara", "gülsüme yaz", "kimseyi ara")
        repeat(50) { queries.forEach { big.matcher.match(it) } } // warm up the JIT
        val runs = 200
        val start = System.nanoTime()
        repeat(runs) { queries.forEach { big.matcher.match(it) } }
        val perLookupMs = (System.nanoTime() - start) / 1_000_000.0 / (runs * queries.size)
        println("G-36 speed: build=${"%.1f".format(buildMs)} ms, lookup=${"%.3f".format(perLookupMs)} ms (2001 contacts)")
        assertTrue("build took $buildMs ms", buildMs < 1000)
        assertTrue("lookup took $perLookupMs ms", perLookupMs < 5.0)
        assertEquals(ContactMatch.One(contacts.last(), exact = true), big.matcher.match("kızıma mesaj yaz"))
    }
}
