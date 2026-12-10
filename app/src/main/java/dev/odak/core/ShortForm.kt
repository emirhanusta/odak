package dev.odak.core

/**
 * Uygulamaların içindeki kısa video bölümleri. Erişilebilirlik servisi ekrandaki görünümlerin
 * kimliklerine bakar; bunlardan biri görünürse bölüm açık demektir. Uygulamalar arayüzlerini
 * güncelledikçe kimlikler değişebilir: bozulursa buradaki listeye yenisini eklemek yeter.
 */
enum class ShortForm(
    val key: String,
    val title: String,
    val app: String,
    val packages: List<String>,
    val viewIds: List<String>,
) {
    YOUTUBE_SHORTS(
        "youtube", "YouTube Shorts", "YouTube",
        listOf("com.google.android.youtube", "app.revanced.android.youtube"),
        listOf("reel_recycler", "reel_watch_player", "reel_player_page_container", "reel_watch_fragment_root"),
    ),
    INSTAGRAM_REELS(
        "instagram", "Instagram Reels", "Instagram",
        listOf("com.instagram.android"),
        listOf("clips_viewer_view_pager", "clips_viewer_container", "clips_video_container"),
    ),
    ;

    companion object {
        private val byPackage = entries.flatMap { sf -> sf.packages.map { it to sf } }.toMap()
        fun forPackage(pkg: String): ShortForm? = byPackage[pkg]
        fun byKey(key: String): ShortForm? = entries.firstOrNull { it.key == key }
    }
}
