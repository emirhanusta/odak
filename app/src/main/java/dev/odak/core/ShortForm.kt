package dev.odak.core

/**
 * Uygulamaların içindeki bağımlılık yapan bölümler (kısa videolar, öneri akışları).
 *
 * [viewIds] olanlar oynatıcı ekranıdır: bu kimliklerden biri görünürse geri tuşuyla çıkılır.
 * [tabTexts] olanlar bir sekmedir: (engelli sekme, geçilecek sekme) adlarından engelli olan seçiliyse
 * diğerine dokunulur. Uygulamalar arayüzlerini güncelledikçe bunlar değişebilir; bozulursa buraya
 * yenisini eklemek yeter.
 */
enum class ShortForm(
    val key: String,
    val title: String,
    val app: String,
    val packages: List<String>,
    val viewIds: List<String> = emptyList(),
    val tabTexts: List<Pair<String, String>> = emptyList(),
    /** Tam ekran video sayfalayıcısının etiketi: ilk video izlenir, başka videoya kaydırılınca geri çıkılır. */
    val pagerTag: String? = null,
    val hint: String = "$app açık kalır",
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
    X_FOR_YOU(
        "x_for_you", "X · Sana özel", "X",
        listOf("com.twitter.android"),
        tabTexts = listOf("Sana özel" to "Takip edilenler", "For you" to "Following"),
        hint = "Takip edilenler akışına geçirilir",
    ),
    X_VIDEO_SCROLL(
        "x_video_scroll", "X · Video kaydırma", "X",
        listOf("com.twitter.android"),
        pagerTag = "ImmersiveVideo",
        hint = "Açtığın video oynar, kaydırınca çıkarılırsın",
    ),
    ;

    companion object {
        private val byPackage = entries.flatMap { sf -> sf.packages.map { it to sf } }.groupBy({ it.first }, { it.second })
        fun forPackage(pkg: String): List<ShortForm> = byPackage[pkg].orEmpty()
        fun byKey(key: String): ShortForm? = entries.firstOrNull { it.key == key }
    }
}
