package com.wye.orbis.data.video

/** 影视条目类型：电影 / 剧集 */
enum class MediaType(val key: String, val label: String) {
    Movie("movie", "电影"),
    Tv("tv", "剧集");

    companion object {
        fun from(value: String?): MediaType? = entries.firstOrNull { it.key == value }
    }
}

/** TMDB 列表 / 搜索里的单条影片（域名模型） */
data class VideoBrief(
    val mediaType: MediaType,
    val tmdbId: Int,
    val title: String,
    val posterPath: String?,
    val backdropPath: String?,
    val year: String,
    val score: Double?,
    val overview: String,
    val genreIds: List<Int> = emptyList(),
)

/** 影库首页分区（分类 + 条目） */
data class VideoSection(val category: VideoCategory, val items: List<VideoBrief>)

/** 首页全屏 Hero 轮播条目（补了 clearlogo / 分级 / 类型名） */
data class HeroItem(
    val brief: VideoBrief,
    val logoPath: String? = null,
    val certification: String? = null,
    val genres: List<String> = emptyList(),
)

/** 影库分类：首页分区 / 分类胶囊 / 三列网格共用 */
enum class VideoCategory(val key: String, val title: String) {
    Trending("trending", "今日趋势"),
    MoviePopular("movie_popular", "热门电影"),
    TvPopular("tv_popular", "人气剧集"),
    MovieTopRated("movie_top_rated", "高分电影"),
    ChineseMovie("chinese_movie", "华语电影");

    companion object {
        fun from(key: String?): VideoCategory? = entries.firstOrNull { it.key == key }
    }
}

/** 剧集的季摘要 */
data class TvSeasonSummary(
    val seasonNumber: Int,
    val name: String,
    val episodeCount: Int,
    val airDate: String? = null,
)

/** 单集信息 */
data class TvEpisode(
    val seasonNumber: Int,
    val episodeNumber: Int,
    val name: String,
    val overview: String,
    val stillPath: String?,
    val runtime: Int?,
    val airDate: String?,
    val score: Double?,
)

/** 详情页完整数据 */
data class VideoDetail(
    val mediaType: MediaType,
    val tmdbId: Int,
    val title: String,
    val overview: String,
    val posterPath: String?,
    val backdropPath: String?,
    val logoPath: String?,
    val score: Double?,
    val releaseDate: String?,
    val year: String,
    val runtimeMinutes: Int?,
    val certification: String?,
    val genres: List<String>,
    val seasons: List<TvSeasonSummary>,
    val numberOfEpisodes: Int?,
    val fromSeed: Boolean = false,
)

/** 继续观看用的单条进度（DataStore JSON 持久化） */
data class WatchProgress(
    val mediaType: String,
    val tmdbId: Int,
    val title: String,
    val posterPath: String?,
    val backdropPath: String?,
    val seasonNumber: Int,
    val episodeNumber: Int,
    val episodeName: String,
    val positionMs: Long,
    val durationMs: Long,
    val updatedAt: Long,
) {
    val key: String get() = "$mediaType:$tmdbId"
}

/** 收藏条目（DataStore JSON 持久化） */
data class VideoFavorite(
    val mediaType: String,
    val tmdbId: Int,
    val title: String,
    val posterPath: String?,
    val backdropPath: String?,
    val year: String,
    val score: Double?,
    val addedAt: Long,
) {
    val key: String get() = "$mediaType:$tmdbId"
}

/** 打开播放页时带的一次性请求 */
data class PlaybackRequest(
    val mediaType: MediaType,
    val tmdbId: Int,
    val title: String,
    val posterPath: String?,
    val backdropPath: String?,
    val seasonNumber: Int,
    val episodes: List<TvEpisode>,
    val episodeIndex: Int,
)

/** 已看 / 进度标记 key 约定 */
fun progressKey(mediaType: MediaType, tmdbId: Int): String = "${mediaType.key}:$tmdbId"

fun watchedKey(mediaType: MediaType, tmdbId: Int, seasonNumber: Int, episodeNumber: Int): String =
    "${mediaType.key}:$tmdbId:$seasonNumber:$episodeNumber"

fun movieWatchedKey(mediaType: MediaType, tmdbId: Int): String = watchedKey(mediaType, tmdbId, 0, 0)

fun showWatchedKey(tmdbId: Int): String = watchedKey(MediaType.Tv, tmdbId, -1, -1)

fun episodeWatchedKey(tmdbId: Int, seasonNumber: Int, episodeNumber: Int): String =
    watchedKey(MediaType.Tv, tmdbId, seasonNumber, episodeNumber)

/** 播放完成时用于打「已看」的 key：电影记整片，剧集记单集 */
fun watchedKeyFor(mediaType: MediaType, tmdbId: Int, seasonNumber: Int, episodeNumber: Int): String =
    if (mediaType == MediaType.Movie) movieWatchedKey(MediaType.Movie, tmdbId)
    else episodeWatchedKey(tmdbId, seasonNumber, episodeNumber)

/** 影视数据源配置：默认免 key 代理；填 key 可切 TMDB 官方 */
data class VideoSourceConfig(
    val serverUrl: String = DEFAULT_SERVER_URL,
    val imageBase: String = DEFAULT_IMAGE_BASE,
    val officialMode: Boolean = false,
    val apiKey: String = "",
) {
    /** 实际生效的接口根地址；官方模式固定走 api.tmdb.org/3 */
    val effectiveBaseUrl: String
        get() {
            val raw = (if (officialMode) OFFICIAL_BASE else serverUrl).trim()
            return if (raw.endsWith("/")) raw else "$raw/"
        }

    companion object {
        const val DEFAULT_SERVER_URL = "https://tmdb.quswer.com/"
        const val DEFAULT_IMAGE_BASE = "https://image.tmdb.org/t/p/"
        const val OFFICIAL_BASE = "https://api.tmdb.org/3/"
    }
}

/** 影视源解析结果（留给后续影视源模块接入） */
data class ResolvedPlaySource(
    val url: String,
    val headers: Map<String, String> = emptyMap(),
)

/**
 * 影视源解析接口占位。
 * 详情页 / 播放页只认这个接口，不关心具体片源；接入片源时替换 AppContainer 里的实现即可。
 */
interface VideoSourceResolver {
    suspend fun resolve(mediaType: MediaType, tmdbId: Int, seasonNumber: Int, episodeNumber: Int): ResolvedPlaySource?
}

/** 默认占位实现：没有接入任何影视源，统一返回 null */
class NoOpVideoSourceResolver : VideoSourceResolver {
    override suspend fun resolve(mediaType: MediaType, tmdbId: Int, seasonNumber: Int, episodeNumber: Int): ResolvedPlaySource? = null
}

/** 拼接 TMDB 图片地址：imageBase + 尺寸 + 路径 */
fun imageUrl(imageBase: String, size: String, path: String?): String? {
    val p = path?.trim().orEmpty()
    if (p.isEmpty()) return null
    if (p.startsWith("http://") || p.startsWith("https://")) return p
    val base = if (imageBase.endsWith("/")) imageBase else "$imageBase/"
    val sized = if (size.isNotBlank()) "$size/" else ""
    return base + sized + p.trimStart('/')
}

/** TMDB 电影 / 剧集类型 id -> 中文名（列表接口只给 genre_ids，用来显示「年份 · 类型」） */
private val MovieGenreNames = mapOf(
    28 to "动作", 12 to "冒险", 16 to "动画", 35 to "喜剧", 80 to "犯罪", 99 to "纪录", 18 to "剧情",
    10751 to "家庭", 14 to "奇幻", 36 to "历史", 27 to "恐怖", 10402 to "音乐", 9648 to "悬疑",
    10749 to "爱情", 878 to "科幻", 10770 to "电视电影", 53 to "惊悚", 10752 to "战争", 37 to "西部",
)

private val TvGenreNames = mapOf(
    10759 to "动作冒险", 16 to "动画", 35 to "喜剧", 80 to "犯罪", 99 to "纪录", 18 to "剧情", 10751 to "家庭",
    10762 to "儿童", 9648 to "悬疑", 10763 to "新闻", 10764 to "真人秀", 10765 to "科幻奇幻", 10766 to "肥皂剧",
    10767 to "脱口秀", 10768 to "战争政治", 37 to "西部",
)

fun genreNames(mediaType: MediaType, genreIds: List<Int>): List<String> {
    val map = if (mediaType == MediaType.Movie) MovieGenreNames else TvGenreNames
    return genreIds.mapNotNull { map[it] }
}

/** 首页请求结果 */
data class VideoHomeResult(
    val heroes: List<HeroItem>,
    val sections: List<VideoSection>,
    val usedSeed: Boolean,
)

/** 分类网格一页数据 */
data class VideoPage(
    val items: List<VideoBrief>,
    val page: Int,
    val totalPages: Int,
    val fromSeed: Boolean = false,
)