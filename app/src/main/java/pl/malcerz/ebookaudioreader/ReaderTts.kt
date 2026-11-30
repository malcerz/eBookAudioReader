package pl.malcerz.ebookaudioreader
import android.content.Context
import pl.czytacz.CzytaczApp
import pl.czytacz.book.Book
import pl.czytacz.book.BookPos
import pl.czytacz.book.Chapter
/** Bridge absolute reader offsets and the original TTS controller. */
object ReaderTts {
    private var key: String? = null
    private var starts = intArrayOf()
    private fun app(c: Context) = c.applicationContext as CzytaczApp
    @JvmStatic fun stop(c: Context) = app(c).speech.stop()
    @JvmStatic fun busy(c: Context): Boolean {
        val s = app(c).speech.state.value
        return s.speaking || s.loading
    }
    @JvmStatic fun error(c: Context): String? = app(c).speech.state.value.error
    @JvmStatic fun clearError(c: Context) = app(c).speech.clearError()
    @JvmStatic fun isBook(c: Context, id: String?): Boolean = id != null && id == key && app(c).speech.state.value.bookId == id
    @JvmStatic fun start(c: Context, text: String, offset: Int, id: String) {
        val start = offset.coerceIn(0,text.length)
        if (start >= text.length) return
        val chunks = ArrayList<Chapter>()
        val offsets = ArrayList<Int>()
        var pos = 0
        while (pos < text.length) {
            var end = (pos+8192).coerceAtMost(text.length)
            if (end < text.length) {
                val boundary = maxOf(text.lastIndexOf('\n',end-1),text.lastIndexOf(' ',end-1))
                if (boundary > pos + 4096) end = boundary + 1
                if (end < text.length && Character.isLowSurrogate(text[end])) end--
            }
            offsets += pos
            chunks += Chapter("",text.substring(pos,end),false)
            pos = end
        }
        starts = offsets.toIntArray()
        key = id
        val chapter = starts.indexOfLast { it <= start }.coerceAtLeast(0)
        val speech = app(c).speech
        speech.clearError()
        speech.start(Book("Czytanie","",chunks),BookPos(chapter,start-starts[chapter]),id)
    }
    @JvmStatic fun startText(c: Context, text: String) = start(c,text,0,"tts-pasted-text")
    @JvmStatic fun wordStart(c: Context): Int {
        val s=app(c).speech.state.value
        return (starts.getOrNull(s.chapter) ?: return -1)+s.wordStart
    }
    @JvmStatic fun wordEnd(c: Context): Int {
        val s=app(c).speech.state.value
        return (starts.getOrNull(s.chapter) ?: return -1)+s.wordEnd
    }
}
