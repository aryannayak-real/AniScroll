package mihon.domain.novelextensionrepo

/**
 * Normalizes novel extension repository URLs.
 *
 * Older AniScroll builds appended `/index.min.json` to repository URLs even when
 * the URL already pointed at a JSON index file. This produced URLs such as
 * `.../plugins.min.json/index.min.json`, which always 404. Strip those accidental
 * suffixes so existing repositories and pasted URLs keep working.
 */
fun normalizeNovelExtensionRepoUrl(raw: String): String {
    var url = raw.trim().trimEnd('/')
    val suffixes = listOf("/index.min.json", "/index.json", "/plugins.min.json", "/plugins.json")
    while (true) {
        val suffix = suffixes.firstOrNull { url.endsWith(it, ignoreCase = true) } ?: break
        val parent = url.dropLast(suffix.length).trimEnd('/')
        // Only strip when the parent is already a JSON index. A normal
        // repository directory may legitimately end with /index.min.json.
        if (!parent.endsWith(".json", ignoreCase = true)) break
        url = parent
    }
    return url
}
