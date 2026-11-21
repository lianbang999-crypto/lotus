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
    /** The topics one long article is divided into (嘉言錄's 釋普通疑惑), each opening at its paragraph. */
    val subheads: List<Subhead> = emptyList(),
)

/** A topic's name standing above paragraph [paragraph] of an article, kept apart from the paragraphs' own numbering. */
data class Subhead(val paragraph: Int, val title: String)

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
    /** The topic that begins at this paragraph, drawn above it as a heading. */
    val subhead: String? = null,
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
