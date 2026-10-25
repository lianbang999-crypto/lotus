package org.foyue.lotus.corpus

data class Shelf(val collections: List<CollectionInfo>)

data class CollectionInfo(
    val id: String,
    val title: String,
    val subtitle: String,
    val books: List<BookInfo>,
)

data class BookInfo(
    val id: String,
    val collectionId: String,
    val title: String,
    val subtitle: String,
    val articleCount: Int,
    val sort: Int = 0,
)

/** A row in a book's table of contents. [part] and [chapter] group rows; either may be blank. */
data class ArticleEntry(
    val id: String,
    val bookId: String,
    val sort: Int,
    val part: String,
    val chapter: String,
    val title: String,
    val summary: String,
    val hasTrans: Boolean,
    val chars: Int,
)

data class Article(
    val id: String,
    val book: BookInfo,
    val title: String,
    val translator: String,
    val summary: String,
    val hasTrans: Boolean,
    val contentHash: String,
    /** The id the source site (and its question-answering service) uses for this article. */
    val sourceRef: String,
    val paragraphs: List<Paragraph>,
    val previousId: String?,
    val nextId: String?,
)

enum class ParagraphKind { Text, Heading, Verse, Question, Answer, Source }

data class Paragraph(
    val index: Int,
    val kind: ParagraphKind,
    val orig: String,
    val trans: String?,
    val source: String?,
    val notes: List<Note>,
)

data class Note(val n: Int, val term: String, val body: String)

data class SearchHit(
    val articleId: String,
    val articleTitle: String,
    val bookTitle: String,
    /** Null for a title match. */
    val paragraph: Int?,
    val snippet: String,
)
