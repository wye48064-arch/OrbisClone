package com.wye.orbis.data.video

/** 内置 / 用户导入影视源标识 */
object VideoSourceIds {
    const val TMDB = "tmdb"
    const val TMDB_NAME = "TMDB"
}

/** 用户导入的影视源（苹果 CMS VOD 接口，参考 orb 的片源格式） */
data class VideoSource(
    val id: String = java.util.UUID.randomUUID().toString(),
    val name: String = "",
    val api: String = "",
    val group: String = "导入",
)

/** 数据源列表状态：TMDB 永远在第一位，其余为已导入片源 */
data class VideoSourceState(
    val imported: List<VideoSource> = emptyList(),
    val selectedId: String = VideoSourceIds.TMDB,
) {
    val tmdb: VideoSource get() = VideoSource(
        id = VideoSourceIds.TMDB,
        name = VideoSourceIds.TMDB_NAME,
        api = "tmdb://trending",
        group = "内置",
    )
    val all: List<VideoSource> get() = listOf(tmdb) + imported
    val selected: VideoSource get() = all.firstOrNull { it.id == selectedId } ?: tmdb
    val isCmsSelected: Boolean get() = selectedId != VideoSourceIds.TMDB
    fun find(id: String): VideoSource? = all.firstOrNull { it.id == id }
}

/** 苹果 CMS 播放线路 / 单集 */
data class VideoPlayEpisode(val title: String, val url: String)
data class VideoPlayLine(val name: String, val episodes: List<VideoPlayEpisode>)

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
    val sourceId: String = VideoSourceIds.TMDB,
    val sourceName: String = VideoSourceIds.TMDB_NAME,
    val vodId: String = "",
    /** 片源备注（清晰度 / 更新集数等，苹果 CMS vod_remarks；源站没有则为空） */
    val remarks: String = "",
) {
    /** 列表/收藏里的唯一 key（TMDB 条目与已导入片源条目不会互相覆盖） */
    val sourceKey: String get() = "$sourceId:${mediaType.key}:$tmdbId"
}

/** 影库首页分区（分类 + 条目）；切片源时 displayTitle 显示片源自身分类名 */
data class VideoSection(
    val category: VideoCategory,
    val items: List<VideoBrief>,
    val displayTitle: String = "",
    val sourceId: String = VideoSourceIds.TMDB,
    val categoryId: String = "",
) {
    val title: String get() = displayTitle.ifBlank { category.title }
}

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
    /** 片源直链：苹果 CMS 解析出的 m3u8 等播放地址；TMDB 条目为空走原解析器 */
    val url: String? = null,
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
    val imdbId: String? = null,
    val cast: List<VideoCast> = emptyList(),
    val similar: List<VideoBrief> = emptyList(),
    val sourceId: String = VideoSourceIds.TMDB,
    val sourceName: String = VideoSourceIds.TMDB_NAME,
    val vodId: String = "",
    val playLines: List<VideoPlayLine> = emptyList(),
) {
    val isCms: Boolean get() = sourceId != VideoSourceIds.TMDB
}

/** 演职人员（TMDB credits.cast） */
data class VideoCast(
    val name: String,
    val character: String,
    val profilePath: String? = null,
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
    /** 苹果 CMS 条目续播：片源、vodId、当前集直链；TMDB 记录为空 */
    val sourceId: String? = null,
    val vodId: String? = null,
    val episodeUrl: String? = null,
    /** 影片年份，用于没有 TMDB 匹配时按「片名 + 年份」生成统一身份（可空以兼容旧 JSON） */
    val year: String? = null,
    /**
     * 统一影片身份：能匹配到 TMDB 时为 "movie:123" / "tv:123"；
     * 匹配不到 TMDB 时为 "title:tv:归一化片名:年份"。旧记录为空时回退旧 key。
     * 可空是为了兼容旧版 DataStore JSON（Gson 不会给缺失字段填 Kotlin 默认值）。
     */
    val identityKey: String? = null,
) {
    /** 统一记录 key：旧记录兼容 "mediaType:tmdbId" */
    val key: String get() = identityKey?.takeIf { it.isNotBlank() } ?: "$mediaType:$tmdbId"
}

/** 某部片记住的当前播放源（用户手动选源或自动找源选中后写入） */
data class VideoSourcePreference(
    val sourceId: String = "",
    val vodId: String = "",
    val sourceName: String = "",
)

/** TMDB 身份 key（与旧版 TMDB 记录 key 完全一致，保证历史记录可直接延续） */
fun tmdbIdentityKey(mediaType: MediaType, tmdbId: Int): String = "${mediaType.key}:$tmdbId"

/** 未匹配到 TMDB 时的统一身份 key：规范化片名 + 年份（避免同名翻拍混在一起） */
fun titleIdentityKey(mediaType: MediaType, title: String, year: String?): String =
    "title:${mediaType.key}:${normalizeVideoTitle(title)}:${year.orEmpty().trim().take(4)}"

/** 同片判定：统一身份相同，或旧记录没有统一身份时按同类型 + 规范化片名匹配 */
fun WatchProgress.matchesFilm(
    mediaTypeKey: String,
    identityKey: String,
    title: String,
    year: String? = null,
): Boolean {
    val targetKey = identityKey.takeIf { it.isNotBlank() }
    if (targetKey != null && key == targetKey) return true
    // 第三方 CMS 解析出来的条目类型固定是 tv，可能与 TMDB 的 movie 不一致；
    // 旧记录也没有统一身份，因此同片判定按规范化片名兜底（年份都明确且不一致时不强行合并）。
    val a = normalizeVideoTitle(this.title)
    val b = normalizeVideoTitle(title)
    val ownYear = this.year.orEmpty().trim().take(4)
    val yy = year.orEmpty().trim().take(4)
    if (ownYear.isNotBlank() && yy.isNotBlank() && ownYear != yy) return false
    return a.isNotEmpty() && a == b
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
    val sourceId: String? = null,
    val vodId: String? = null,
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
    val fromStart: Boolean = false,
    val sourceId: String = VideoSourceIds.TMDB,
    val vodId: String = "",
    /** 苹果 CMS 多线路；播放页换线路时用，TMDB 为空 */
    val playLines: List<VideoPlayLine> = emptyList(),
    /** 片名年份（自动找源搜索用） */
    val year: String = "",
    /** 统一影片身份 key（继续观看合并 / 记住当前源用）；空时回退 mediaType:tmdbId */
    val identityKey: String = "",
    val sourceName: String = "",
    /** 自动找源得到的候选源（失败/卡顿自动切下一个，最多尝试 3 个） */
    val fallbackSources: List<VideoSourceSearchRow> = emptyList(),
) {
    val effectiveIdentityKey: String
        get() = identityKey.takeIf { it.isNotBlank() } ?: "${mediaType.key}:$tmdbId"
}

/** 苹果 CMS vodId 字符串 -> 稳定正整数 id（复用于现有 TMDB Int 路由与进度/收藏 key） */
fun cmsSyntheticId(sourceId: String, vodId: String): Int {
    val hash = "$sourceId|$vodId".hashCode()
    return if (hash == Int.MIN_VALUE) 1 else kotlin.math.abs(hash).coerceAtLeast(1)
}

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

/** 分类页排序方式 */
enum class VideoSort(val key: String, val label: String, val movieSort: String, val tvSort: String) {
    Popular("popular", "热度", "popularity.desc", "popularity.desc"),
    Rating("rating", "评分", "vote_average.desc", "vote_average.desc"),
    Newest("newest", "最新", "primary_release_date.desc", "first_air_date.desc");

    fun tmdbSort(isTv: Boolean): String = if (isTv) tvSort else movieSort

    companion object {
        fun from(key: String?): VideoSort? = entries.firstOrNull { it.key == key }
    }
}

/** 分类页筛选用类型（中文名） */
data class GenreOption(val id: Int, val name: String)

/** TMDB 电影类型 id -> 中文名（全量 19 个官方类型） */
val MovieGenreOptions: List<GenreOption> = listOf(
    GenreOption(28, "动作"),
    GenreOption(12, "冒险"),
    GenreOption(16, "动画"),
    GenreOption(35, "喜剧"),
    GenreOption(80, "犯罪"),
    GenreOption(99, "纪录"),
    GenreOption(18, "剧情"),
    GenreOption(10751, "家庭"),
    GenreOption(14, "奇幻"),
    GenreOption(36, "历史"),
    GenreOption(27, "恐怖"),
    GenreOption(10402, "音乐"),
    GenreOption(9648, "悬疑"),
    GenreOption(10749, "爱情"),
    GenreOption(878, "科幻"),
    GenreOption(10770, "电视电影"),
    GenreOption(53, "惊悚"),
    GenreOption(10752, "战争"),
    GenreOption(37, "西部"),
)

/** TMDB 剧集类型 id -> 中文名（全量 16 个官方类型） */
val TvGenreOptions: List<GenreOption> = listOf(
    GenreOption(10759, "动作冒险"),
    GenreOption(16, "动画"),
    GenreOption(35, "喜剧"),
    GenreOption(80, "犯罪"),
    GenreOption(99, "纪录"),
    GenreOption(18, "剧情"),
    GenreOption(10751, "家庭"),
    GenreOption(10762, "儿童"),
    GenreOption(9648, "悬疑"),
    GenreOption(10763, "新闻"),
    GenreOption(10764, "真人秀"),
    GenreOption(10765, "科幻奇幻"),
    GenreOption(10766, "肥皂剧"),
    GenreOption(10767, "脱口秀"),
    GenreOption(10768, "战争政治"),
    GenreOption(37, "西部"),
)

private val MovieGenreNames: Map<Int, String> = MovieGenreOptions.associate { it.id to it.name }
private val TvGenreNames: Map<Int, String> = TvGenreOptions.associate { it.id to it.name }

fun genreNames(mediaType: MediaType, genreIds: List<Int>): List<String> {
    val map = if (mediaType == MediaType.Movie) MovieGenreNames else TvGenreNames
    return genreIds.mapNotNull { map[it] }
}

/** 分类页可选的类型列表：剧集分类用剧集类型，其余用电影类型 */
fun genreOptionsFor(category: VideoCategory): List<GenreOption> =
    if (category == VideoCategory.TvPopular) TvGenreOptions else MovieGenreOptions

fun genreNameOf(category: VideoCategory, genreId: Int?): String? =
    genreId?.let { id -> genreOptionsFor(category).firstOrNull { it.id == id }?.name }
        ?: genreId?.let { id -> (MovieGenreOptions + TvGenreOptions).firstOrNull { it.id == id }?.name }

/** 各分类的默认排序（高分为评分，其余为热度） */
fun defaultSortFor(category: VideoCategory): VideoSort =
    if (category == VideoCategory.MovieTopRated) VideoSort.Rating else VideoSort.Popular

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