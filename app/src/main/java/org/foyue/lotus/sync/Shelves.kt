package org.foyue.lotus.sync

import org.foyue.lotus.corpus.CorpusStore
import java.io.File

/**
 * Files kept in a folder to each owner (`<root>/<owner>/<file>`): a page's photos, a message's attachments. Only names
 * a backup would take are carried, and the staged ones (picked, not yet saved) never are.
 */
class FolderShelf(
    override val kind: String,
    private val root: File,
    private val names: Regex,
    private val owner: (String) -> Boolean,
) : FileShelf {
    override fun held(): Map<String, File> = root.listFiles().orEmpty()
        .filter { it.isDirectory && it.name != STAGED && OWNER.matches(it.name) }
        .flatMap { dir -> dir.listFiles().orEmpty().filter { it.isFile && names.matches(it.name) }.map { "${dir.name}/${it.name}" to it } }
        .toMap()

    override fun placeOf(name: String): File? {
        val who = name.substringBefore('/', "")
        val file = name.substringAfter('/', "")
        if (who == STAGED || !OWNER.matches(who) || !names.matches(file)) return null
        return File(File(root, who), file)
    }

    override fun owned(name: String): Boolean = owner(name.substringBefore('/'))

    override suspend fun removed(name: String, file: File) {
        file.delete()
        file.parentFile?.takeIf { it.listFiles().isNullOrEmpty() }?.delete()
    }

    companion object {
        private const val STAGED = "staged"
        private val OWNER = Regex("[0-9A-Za-z-]{1,64}")

        /** An attached file's name, as a backup takes it: its place, its name, a picture or words. */
        val ATTACHED = Regex("[^/\\\\\u0000]{1,120}\\.(?:jpg|txt)")
    }
}

/** The books of the user's own, each one pack in the library's folder; one that comes is taken into the library. */
class OwnBookShelf(private val dir: () -> File, private val corpus: CorpusStore) : FileShelf {
    override val kind = "book"

    override fun held(): Map<String, File> = dir().listFiles().orEmpty()
        .filter { it.isFile && it.name.endsWith(DB) && ID.matches(it.name.removeSuffix(DB)) }
        .associateBy { it.name.removeSuffix(DB) }

    override fun placeOf(name: String): File? = if (ID.matches(name)) File(dir(), name + DB) else null

    override suspend fun arrived(name: String, file: File) = corpus.addPack(file, name)

    override suspend fun removed(name: String, file: File) = corpus.removeBook(name)

    private companion object {
        const val DB = ".db"
        val ID = Regex("${CorpusStore.OWN}-[0-9a-f]{8}")
    }
}
