package org.foyue.lotus.feature.reader

import androidx.annotation.DrawableRes
import org.foyue.lotus.R

/**
 * A book's small cover picture, by its collection, drawn as Lifebear's stickers are (thin
 * outline, flat fill; tools/art/Cells.java and Cutout.java): 文鈔 are letters, so a letter and a brush; the five
 * sutras a scroll before the western sun; 大安's talks a desk with a book and a mala; a book of
 * the reader's own a book and a pencil; any other book an open book with a bodhi leaf.
 */
@DrawableRes
fun coverOf(collectionId: String): Int = when (collectionId) {
    "wenchao" -> R.drawable.cover_letters
    "jing" -> R.drawable.cover_scroll
    "daan" -> R.drawable.cover_desk
    // The collection books of the reader's own are kept in.
    "mine" -> R.drawable.cover_own
    else -> R.drawable.cover_book
}
