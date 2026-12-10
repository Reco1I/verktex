package com.reco1l.verktex

/**
 * The files [Platform.pickFiles] lets the user pick: those with one of the [extensions] (lowercase,
 * without the dot), or of one of the [mimeTypes] where the platform's picker filters by type. Any
 * file when both are empty.
 *
 * Extensions are what's checked: a platform whose picker only filters by type (Android) offers
 * every file when there are extensions, as most of them (e.g. `.osz`) have no registered type, and
 * leaves out the picked ones without one of them.
 */
class FileFilter(
    val extensions: List<String> = emptyList(),
    val mimeTypes: List<String> = emptyList(),
) {

    /**
     * Whether a file named [name] is one of these, by its extension.
     */
    fun accepts(name: String) = extensions.isEmpty() || name.substringAfterLast('.', "").lowercase() in extensions

    companion object {

        /**
         * Any file.
         */
        val Any = FileFilter()

        /**
         * The name a picked file is copied as: [name] without the folders a malicious source might
         * include, or [fallback] when nothing is left.
         */
        internal fun safeName(name: String?, fallback: String) =
            name?.substringAfterLast('/')?.substringAfterLast('\\')?.takeIf { it.isNotBlank() && it != "." && it != ".." } ?: fallback
    }
}
