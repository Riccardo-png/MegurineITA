package moe.megurine.music.ui.utils
import moe.megurine.music.music.Song

enum class LibrarySortKey(val label: String) {
    TITLE("Titolo"),
    ARTIST("Artisti"),
    ALBUM("Album"),
    FILE_SIZE("Dimensione file"),
    ADDED_TIME("Data di aggiunta"),
    DURATION("Durata"),
}

enum class LibrarySortTarget {
    LOCAL,
    CLOUD,
    FOLDER,
}

data class LibrarySortSelection(
    val key: LibrarySortKey = LibrarySortKey.TITLE,
    val descending: Boolean = false,
)

data class LibrarySortState(
    val local: LibrarySortSelection = LibrarySortSelection(),
    val cloud: LibrarySortSelection = LibrarySortSelection(),
    val folder: LibrarySortSelection = LibrarySortSelection(),
)

fun List<Song>.sortedForLibrary(
    key: LibrarySortKey,
    descending: Boolean,
): List<Song> {
    if (isEmpty()) return this
    val comparator: Comparator<Song> = when (key) {
        LibrarySortKey.TITLE -> compareBy(String.CASE_INSENSITIVE_ORDER) { it.name }
        LibrarySortKey.ARTIST -> compareBy(String.CASE_INSENSITIVE_ORDER) { it.artistText }
        LibrarySortKey.ALBUM -> compareBy(String.CASE_INSENSITIVE_ORDER) { it.albumText }
        LibrarySortKey.FILE_SIZE -> compareBy { it.fileSizeBytes }
        LibrarySortKey.ADDED_TIME -> compareBy { it.addedAtMs }
        LibrarySortKey.DURATION -> compareBy { it.durationMs }
    }
    return sortedWith(if (descending) comparator.reversed() else comparator)
}
