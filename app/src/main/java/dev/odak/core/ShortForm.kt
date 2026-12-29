package dev.odak.core

import dev.odak.R
import dev.odak.tr

/**
 * Addictive parts inside apps (short videos, recommendation feeds).
 *
 * Those with [viewIds] are a player screen: if one of these ids is visible, Odak leaves it with the back button.
 * Those with [tabTexts] are a tab: (blocked tab, tab to switch to). If the blocked one is selected,
 * the other one is tapped. These can change when the apps update their layout; if one breaks,
 * adding the new name here is enough.
 */
enum class ShortForm(
    val key: String,
    private val titleText: () -> String,
    val app: String,
    val packages: List<String>,
    val viewIds: List<String> = emptyList(),
    val tabTexts: List<Pair<String, String>> = emptyList(),
    /** Tag of the full screen video pager: the first video plays, swiping to another one leaves the player. */
    val pagerTag: String? = null,
    /** Is it offered in this edition? */
    val available: Boolean = true,
    private val hintText: (String) -> String = { tr(R.string.itself_stays_open, it) },
) {
    YOUTUBE_SHORTS(
        "youtube", { "YouTube Shorts" }, "YouTube",
        listOf("com.google.android.youtube", "app.revanced.android.youtube"),
        listOf("reel_recycler", "reel_watch_player", "reel_player_page_container", "reel_watch_fragment_root"),
    ),
    INSTAGRAM_REELS(
        "instagram", { "Instagram Reels" }, "Instagram",
        listOf("com.instagram.android"),
        listOf("clips_viewer_view_pager", "clips_viewer_container", "clips_video_container"),
    ),
    X_FOR_YOU(
        "x_for_you", { tr(R.string.x_for_you) }, "X",
        listOf("com.twitter.android"),
        tabTexts = listOf("Sana özel" to "Takip edilenler", "For you" to "Following"),
        available = Edition.X_FEEDS,
        hintText = { tr(R.string.switches_you_to_the_following_feed) },
    ),
    X_VIDEO_SCROLL(
        "x_video_scroll", { tr(R.string.x_video_scrolling) }, "X",
        listOf("com.twitter.android"),
        pagerTag = "ImmersiveVideo",
        available = Edition.X_FEEDS,
        hintText = { tr(R.string.the_video_you_open_plays_scrolling) },
    ),
    ;

    val title: String get() = titleText()
    val hint: String get() = hintText(app)

    companion object {
        /** The feeds offered in this edition. */
        val all: List<ShortForm> = entries.filter { it.available }
        private val byPackage = all.flatMap { sf -> sf.packages.map { it to sf } }.groupBy({ it.first }, { it.second })
        fun forPackage(pkg: String): List<ShortForm> = byPackage[pkg].orEmpty()
        fun byKey(key: String): ShortForm? = all.firstOrNull { it.key == key }
    }
}
