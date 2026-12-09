package ani.dantotsu.parsers

/** A novel parser whose chapters are delivered as an HTML document. */
abstract class HtmlNovelParser : NovelParser() {
    abstract suspend fun loadChapterHtml(chapterPath: String): String
}
