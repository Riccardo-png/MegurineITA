package moe.megurine.music.music

enum class ProfileSection(val title: String) {
    Albums("Album"),
    Favorites("Preferiti"),
    Playlists("Playlist"),
    FollowedArtists("Artisti seguiti"),
}

data class ProfileSectionItem(
    val section: ProfileSection,
    val visible: Boolean,
)

val DEFAULT_PROFILE_LAYOUT: List<ProfileSectionItem> =
    ProfileSection.entries.map { ProfileSectionItem(it, true) }
