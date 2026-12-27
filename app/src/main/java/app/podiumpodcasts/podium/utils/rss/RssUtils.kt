package app.podiumpodcasts.podium.utils.rss

import app.podiumpodcasts.podium.api.db.model.PodcastEpisodeModel
import app.podiumpodcasts.podium.api.db.model.PodcastModel
import app.podiumpodcasts.podium.api.model.PodcastPreviewModel
import app.podiumpodcasts.podium.ui.parseItunesDuration
import app.podiumpodcasts.podium.ui.parsePubDate
import com.prof18.rssparser.model.RssChannel
import com.prof18.rssparser.model.RssItem

fun RssChannel.toPodcast(
    origin: String,
    fileSize: Long,
    oldPodcast: PodcastModel?,
    fallbackPreview: PodcastPreviewModel? = null
): PodcastModel {
    return PodcastModel(
        origin = origin,
        link = link?.takeIf { it.isNotBlank() } ?: fallbackPreview?.link.orEmpty(),
        title = title?.takeIf { it.isNotBlank() } ?: fallbackPreview?.title.orEmpty(),
        description = description?.takeIf { it.isNotBlank() } ?: fallbackPreview?.description.orEmpty(),
        author = itunesChannelData?.author?.takeIf { it.isNotBlank() }
            ?: fallbackPreview?.author.orEmpty(),
        imageUrl = image?.url?.takeIf { it.isNotBlank() }
            ?: fallbackPreview?.imageUrl.orEmpty(),
        imageSeedColor = oldPodcast?.imageSeedColor ?: 0,
        languageCode = fallbackPreview?.languageCode ?: "unknown",
        fileSize = fileSize,

        overrideTitle = oldPodcast?.overrideTitle ?: "",
        skipBeginning = oldPodcast?.skipBeginning ?: 0,
        skipEnding = oldPodcast?.skipEnding ?: 0
    )
}

fun RssItem.toPodcastEpisode(
    podcast: PodcastModel,
    new: Boolean = false
): PodcastEpisodeModel {
    val isYouTubeFeed = podcast.origin.contains("youtube.com/feeds/videos.xml")
    return PodcastEpisodeModel(
        id = "${podcast.origin}:$guid",
        guid = guid ?: "",
        origin = podcast.origin,
        link = link ?: "",
        title = title ?: "",
        description = description ?: "",
        imageUrl = (itunesItemData?.image ?: image ?: "").ifBlank { podcast.imageUrl },
        author = author ?: "",
        pubDate = parsePubDate(pubDate ?: ""),
        duration = if (isYouTubeFeed) -1 else itunesItemData?.duration?.let {
            parseItunesDuration(it)
        } ?: -1,
        audioUrl = if (isYouTubeFeed) "" else audio ?: video ?: "",
        podcastTitle = podcast.title,
        imageSeedColor = podcast.imageSeedColor,
        new = new
    )
}