package com.wye.orbis.data.video

import android.content.Context
import android.util.Log
import com.google.gson.Gson
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.first
import okhttp3.OkHttpClient
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import java.util.concurrent.ConcurrentHashMap

/**
 * 影库数据仓库：
 * - 默认走免 key 代理 https://tmdb.quswer.com/（路径不带 /3）；设置开启官方模式后改走 api.tmdb.org/3 并附带 Key
 * - 首页 5 个分区并行请求；单个分区失败/为空直接隐藏该分区
 * - 全部没有数据（断网 / 代理挂了）时用随包种子数据撑住首页版式
 * - 详情 / 季集 / 搜索同样失败兜底到种子；影视源不在这里接入
 */
class VideoRepository(
    private val context: Context,
    private val settingsStore: VideoSettingsStore,
    okHttpClient: OkHttpClient,
) {
    private val gson = Gson()
    private val apis = ConcurrentHashMap<String, TmdbApi>()
    private val client: OkHttpClient = okHttpClient.newBuilder().build()
    private val seedBriefs: List<VideoBrief> by lazy { loadSeedBriefs() }

    private fun apiFor(config: VideoSourceConfig): TmdbApi {
        val base = config.effectiveBaseUrl
        return apis.getOrPut(base) {
            Retrofit.Builder()
                .baseUrl(base)
                .client(client)
                .addConverterFactory(GsonConverterFactory.create(gson))
                .build()
                .create(TmdbApi::class.java)
        }
    }

    private suspend fun currentConfig(): VideoSourceConfig = settingsStore.settings.first()

    /** Key 为 JWT（Read Access Token）走 Bearer，否则走 api_key 查询参数；仅官方模式附带 */
    private fun authHeader(config: VideoSourceConfig): String? =
        if (config.officialMode && config.apiKey.startsWith("eyJ")) "Bearer ${config.apiKey}" else null

    private fun apiKeyParam(config: VideoSourceConfig): String? =
        if (config.officialMode && config.apiKey.isNotBlank() && !config.apiKey.startsWith("eyJ")) config.apiKey else null

    /* ------------------------------ 映射 ------------------------------ */

    private fun mapItem(item: TmdbItem, defaultMediaType: String?): VideoBrief? {
        val id = item.id ?: return null
        if (id <= 0) return null
        val rawType = item.mediaType?.takeIf { it == "movie" || it == "tv" } ?: defaultMediaType
        val mediaType = MediaType.from(rawType) ?: return null
        val title = listOf(item.title, item.name, item.originalTitle, item.originalName)
            .firstOrNull { !it.isNullOrBlank() }?.trim().orEmpty()
        if (title.isEmpty()) return null
        val date = item.releaseDate?.takeIf { it.isNotBlank() } ?: item.firstAirDate.orEmpty()
        val year = if (date.length >= 4) date.take(4) else ""
        val poster = item.posterPath?.takeIf { it.isNotBlank() }
        val backdrop = item.backdropPath?.takeIf { it.isNotBlank() } ?: poster
        return VideoBrief(
            mediaType = mediaType,
            tmdbId = id,
            title = title,
            posterPath = poster,
            backdropPath = backdrop,
            year = year,
            score = item.voteAverage?.takeIf { it > 0.0 },
            overview = item.overview.orEmpty().trim(),
            genreIds = item.genreIds.orEmpty(),
        )
    }

    private fun defaultMediaType(category: VideoCategory): String? = when (category) {
        VideoCategory.Trending -> null
        VideoCategory.MoviePopular, VideoCategory.MovieTopRated, VideoCategory.ChineseMovie -> "movie"
        VideoCategory.TvPopular -> "tv"
    }

    private suspend fun requestCategory(api: TmdbApi, config: VideoSourceConfig, category: VideoCategory, page: Int): TmdbListResponse {
        val key = apiKeyParam(config)
        val auth = authHeader(config)
        return when (category) {
            VideoCategory.Trending -> api.trendingDay(page = page, apiKey = key, authorization = auth)
            VideoCategory.MoviePopular -> api.moviePopular(page = page, apiKey = key, authorization = auth)
            VideoCategory.TvPopular -> api.tvPopular(page = page, apiKey = key, authorization = auth)
            VideoCategory.MovieTopRated -> api.movieTopRated(page = page, apiKey = key, authorization = auth)
            VideoCategory.ChineseMovie -> api.discoverMovie(originalLanguage = "zh", page = page, apiKey = key, authorization = auth)
        }
    }

    private suspend fun fetchCategoryItems(api: TmdbApi, config: VideoSourceConfig, category: VideoCategory, page: Int): List<VideoBrief> {
        val response = requestCategory(api, config, category, page)
        val defaultType = defaultMediaType(category)
        return response.results.orEmpty().mapNotNull { mapItem(it, defaultType) }
    }

    private fun pickLogo(logos: List<TmdbImage>?): String? {
        val list = logos.orEmpty().filter { !it.filePath.isNullOrBlank() }
        if (list.isEmpty()) return null
        val zh = list.filter { it.language == "zh" }
        val en = list.filter { it.language == "en" }
        val pool = when {
            zh.isNotEmpty() -> zh
            en.isNotEmpty() -> en
            else -> list
        }
        return pool.maxByOrNull { it.voteAverage ?: 0.0 }?.filePath
    }

    private fun pickCertification(movie: Boolean, detail: TmdbDetail): String? {
        val preferred = listOf("CN", "US", "HK", "TW")
        if (movie) {
            val countries = detail.releaseDates?.results.orEmpty()
            preferred.forEach { code ->
                val entry = countries.firstOrNull { it.country == code }
                val cert = entry?.releaseDates.orEmpty().firstOrNull { !it.certification.isNullOrBlank() }?.certification
                if (!cert.isNullOrBlank()) return cert.trim()
            }
            return countries.flatMap { it.releaseDates.orEmpty() }
                .firstOrNull { !it.certification.isNullOrBlank() }?.certification?.trim()
        }
        val ratings = detail.contentRatings?.results.orEmpty()
        preferred.forEach { code ->
            val rating = ratings.firstOrNull { it.country == code }?.rating
            if (!rating.isNullOrBlank()) return rating.trim()
        }
        return ratings.firstOrNull { !it.rating.isNullOrBlank() }?.rating?.trim()
    }

    private fun mapDetail(d: TmdbDetail, mediaType: MediaType, id: Int, fallback: VideoBrief?): VideoDetail {
        val title = listOf(d.title, d.name, fallback?.title)
            .firstOrNull { !it.isNullOrBlank() }?.trim().orEmpty().ifEmpty { fallback?.title.orEmpty() }
        val date = (if (mediaType == MediaType.Movie) d.releaseDate else d.firstAirDate)?.takeIf { it.isNotBlank() }
        val runtime = d.runtime?.takeIf { it > 0 } ?: d.episodeRunTime?.firstOrNull { it > 0 }
        val seasons = d.seasons.orEmpty().mapNotNull { s ->
            val number = s.seasonNumber ?: return@mapNotNull null
            TvSeasonSummary(
                seasonNumber = number,
                name = s.name?.takeIf { it.isNotBlank() } ?: "第 $number 季",
                episodeCount = s.episodeCount ?: 0,
                airDate = s.airDate,
            )
        }
        val genres = d.genres.orEmpty().mapNotNull { it.name?.trim()?.takeIf { name -> name.isNotEmpty() } }
        val cast = d.credits?.cast.orEmpty().mapNotNull { c ->
            val name = c.name?.trim().orEmpty()
            if (name.isEmpty()) null else VideoCast(
                name = name,
                character = c.character?.trim().orEmpty(),
                profilePath = c.profilePath?.takeIf { it.isNotBlank() },
            )
        }.take(20)
        val similar = d.similar?.results.orEmpty().mapNotNull { mapItem(it, mediaType.key) }
            .filter { it.tmdbId != id }
            .distinctBy { it.mediaType to it.tmdbId }
            .take(12)
        return VideoDetail(
            mediaType = mediaType,
            tmdbId = id,
            title = title.ifEmpty { fallback?.title.orEmpty() },
            overview = d.overview?.trim().orEmpty().ifEmpty { fallback?.overview.orEmpty() },
            posterPath = d.posterPath?.takeIf { it.isNotBlank() } ?: fallback?.posterPath,
            backdropPath = d.backdropPath?.takeIf { it.isNotBlank() } ?: fallback?.backdropPath,
            logoPath = pickLogo(d.images?.logos),
            score = d.voteAverage?.takeIf { it > 0.0 } ?: fallback?.score,
            releaseDate = date,
            year = date?.take(4) ?: fallback?.year.orEmpty(),
            runtimeMinutes = runtime,
            certification = pickCertification(mediaType == MediaType.Movie, d),
            genres = genres,
            seasons = seasons,
            numberOfEpisodes = d.numberOfEpisodes,
            fromSeed = false,
            imdbId = d.imdbId?.takeIf { it.isNotBlank() } ?: d.externalIds?.imdbId?.takeIf { it.isNotBlank() },
            cast = cast,
            similar = similar,
        )
    }

    /* ------------------------------ 首页 ------------------------------ */

    suspend fun fetchHome(): VideoHomeResult = coroutineScope {
        val config = currentConfig()
        val api = apiFor(config)
        val live: Map<VideoCategory, List<VideoBrief>> = VideoCategory.entries.map { category ->
            async {
                category to runCatching { fetchCategoryItems(api, config, category, 1) }
                    .onFailure { Log.w(TAG, "fetch ${category.key} failed: ${it.message}") }
                    .getOrDefault(emptyList())
            }
        }.awaitAll().toMap()

        if (live.values.none { it.isNotEmpty() }) {
            return@coroutineScope VideoHomeResult(
                heroes = seedHeroes(),
                sections = seedSections(),
                usedSeed = true,
            )
        }

        val sections = VideoCategory.entries.mapNotNull { category ->
            val items = live[category].orEmpty()
            if (items.isEmpty()) null else VideoSection(category, items)
        }
        val candidates = live[VideoCategory.Trending].orEmpty()
            .ifEmpty { sections.firstOrNull()?.items.orEmpty() }
            .filter { !it.backdropPath.isNullOrBlank() }
            .take(5)
        val heroes = candidates.map { brief ->
            runCatching { enrichHero(api, config, brief) }.getOrNull() ?: HeroItem(brief = brief)
        }
        VideoHomeResult(heroes = heroes, sections = sections, usedSeed = false)
    }

    /** 给 Hero 补 clearlogo / 分级 / 类型名；失败就用裸 brief（界面退回大标题字） */
    private suspend fun enrichHero(api: TmdbApi, config: VideoSourceConfig, brief: VideoBrief): HeroItem {
        val key = apiKeyParam(config)
        val auth = authHeader(config)
        val detail = if (brief.mediaType == MediaType.Movie) {
            api.movieDetail(brief.tmdbId, apiKey = key, authorization = auth)
        } else {
            api.tvDetail(brief.tmdbId, apiKey = key, authorization = auth)
        }
        val mapped = mapDetail(detail, brief.mediaType, brief.tmdbId, brief)
        return HeroItem(
            brief = brief,
            logoPath = mapped.logoPath,
            certification = mapped.certification,
            genres = mapped.genres,
        )
    }

    /* ------------------------------ 详情 / 季集 ------------------------------ */

    suspend fun fetchDetail(mediaType: MediaType, tmdbId: Int): VideoDetail? {
        val fallback = seedBriefs.firstOrNull { it.mediaType == mediaType && it.tmdbId == tmdbId }
        val config = currentConfig()
        val api = apiFor(config)
        val key = apiKeyParam(config)
        val auth = authHeader(config)
        val network = runCatching {
            if (mediaType == MediaType.Movie) {
                api.movieDetail(tmdbId, apiKey = key, authorization = auth)
            } else {
                api.tvDetail(tmdbId, apiKey = key, authorization = auth)
            }
        }.onFailure { Log.w(TAG, "detail $mediaType/$tmdbId failed: ${it.message}") }.getOrNull()

        if (network != null && (network.id ?: 0) != 0) {
            return mapDetail(network, mediaType, tmdbId, fallback)
        }
        return fallback?.let { seedDetail(it) }
    }

    suspend fun fetchSeason(tvId: Int, seasonNumber: Int): List<TvEpisode> {
        val config = currentConfig()
        val api = apiFor(config)
        val response = runCatching {
            api.tvSeason(tvId, seasonNumber, apiKey = apiKeyParam(config), authorization = authHeader(config))
        }.onFailure { Log.w(TAG, "season $tvId/$seasonNumber failed: ${it.message}") }.getOrNull() ?: return emptyList()
        return response.episodes.orEmpty().mapNotNull { e ->
            val number = e.episodeNumber ?: return@mapNotNull null
            TvEpisode(
                seasonNumber = e.seasonNumber ?: seasonNumber,
                episodeNumber = number,
                name = e.name?.takeIf { it.isNotBlank() } ?: "第 $number 集",
                overview = e.overview.orEmpty().trim(),
                stillPath = e.stillPath?.takeIf { it.isNotBlank() },
                runtime = e.runtime?.takeIf { it > 0 },
                airDate = e.airDate,
                score = e.voteAverage?.takeIf { it > 0.0 },
            )
        }.sortedBy { it.episodeNumber }
    }

    /* ------------------------------ 分类 / 搜索 ------------------------------ */

    /**
     * 分类页分页数据。
     * 未加筛选时保持原接口（trending / popular / top_rated / discover 华语）；
     * 带类型 / 年份 / 排序筛选（或华语电影）时走 TMDB discover（movie 或 tv）。
     */
    suspend fun fetchCategoryPage(
        category: VideoCategory,
        page: Int,
        genreId: Int? = null,
        year: Int? = null,
        sort: VideoSort? = null,
    ): VideoPage {
        val config = currentConfig()
        val api = apiFor(config)
        val key = apiKeyParam(config)
        val auth = authHeader(config)
        val useDiscover = category == VideoCategory.ChineseMovie || genreId != null || year != null || sort != null
        val response = runCatching {
            if (useDiscover) {
                val isTv = category == VideoCategory.TvPopular
                val sortBy = (sort ?: defaultSortFor(category)).tmdbSort(isTv)
                val voteFloor = if (sortBy.startsWith("vote_average")) 100 else null
                if (isTv) {
                    api.discoverTv(
                        withGenres = genreId,
                        year = year,
                        sortBy = sortBy,
                        voteCountGte = voteFloor,
                        page = page,
                        apiKey = key,
                        authorization = auth,
                    )
                } else {
                    api.discoverMovie(
                        originalLanguage = if (category == VideoCategory.ChineseMovie) "zh" else null,
                        withGenres = genreId,
                        year = year,
                        sortBy = sortBy,
                        voteCountGte = voteFloor,
                        page = page,
                        apiKey = key,
                        authorization = auth,
                    )
                }
            } else {
                requestCategory(api, config, category, page)
            }
        }.onFailure { Log.w(TAG, "category ${category.key} p$page failed: ${it.message}") }.getOrNull()
        val defaultType = defaultMediaType(category)
        val items = response?.results.orEmpty().mapNotNull { mapItem(it, defaultType) }
        if (items.isEmpty() && page == 1) {
            val base = seedCategoryItems(category)
            val seed = applySeedFilters(base, genreId, year, sort).ifEmpty { base }
            return VideoPage(items = seed, page = 1, totalPages = 1, fromSeed = seed.isNotEmpty())
        }
        val totalPages = (response?.totalPages ?: 1).coerceAtLeast(1)
        return VideoPage(items = items, page = page, totalPages = totalPages, fromSeed = false)
    }

    /** 种子兜底时也能响应类型 / 年份 / 排序筛选 */
    private fun applySeedFilters(
        source: List<VideoBrief>,
        genreId: Int?,
        year: Int?,
        sort: VideoSort?,
    ): List<VideoBrief> {
        var list = source
        if (genreId != null) list = list.filter { it.genreIds.contains(genreId) }
        if (year != null) list = list.filter { it.year == year.toString() }
        list = when (sort) {
            VideoSort.Rating -> list.sortedByDescending { it.score ?: 0.0 }
            VideoSort.Newest -> list.sortedByDescending { it.year }
            VideoSort.Popular -> list
            null -> list
        }
        return list
    }

    suspend fun search(query: String): List<VideoBrief> {
        val q = query.trim()
        if (q.isEmpty()) return emptyList()
        val config = currentConfig()
        val api = apiFor(config)
        val response = runCatching {
            api.searchMulti(query = q, apiKey = apiKeyParam(config), authorization = authHeader(config))
        }.onFailure { Log.w(TAG, "search failed: ${it.message}") }.getOrNull()
        val items = response?.results.orEmpty().mapNotNull { mapItem(it, null) }
        if (items.isNotEmpty()) return items
        return seedBriefs.filter { it.title.contains(q, ignoreCase = true) || it.overview.contains(q, ignoreCase = true) }
    }

    /* ------------------------------ 种子数据兜底 ------------------------------ */

    private fun loadSeedBriefs(): List<VideoBrief> = runCatching {
        val json = context.assets.open("video_seed.json").bufferedReader(Charsets.UTF_8).use { it.readText() }
        val array = gson.fromJson(json, Array<TmdbItem>::class.java)?.toList().orEmpty()
        array.mapNotNull { mapItem(it, it.mediaType) }
    }.getOrDefault(emptyList())

    private fun seedHeroes(): List<HeroItem> =
        seedBriefs.filter { !it.backdropPath.isNullOrBlank() }.take(5).map { HeroItem(brief = it) }

    private fun seedSections(): List<VideoSection> {
        val movies = seedBriefs.filter { it.mediaType == MediaType.Movie }
        val shows = seedBriefs.filter { it.mediaType == MediaType.Tv }
        val topRated = movies.sortedByDescending { it.score ?: 0.0 }
        return listOf(
            VideoSection(VideoCategory.Trending, seedBriefs),
            VideoSection(VideoCategory.MoviePopular, movies),
            VideoSection(VideoCategory.TvPopular, shows),
            VideoSection(VideoCategory.MovieTopRated, topRated),
        ).filter { it.items.isNotEmpty() }
    }

    private fun seedCategoryItems(category: VideoCategory): List<VideoBrief> = when (category) {
        VideoCategory.Trending -> seedBriefs
        VideoCategory.MoviePopular -> seedBriefs.filter { it.mediaType == MediaType.Movie }
        VideoCategory.TvPopular -> seedBriefs.filter { it.mediaType == MediaType.Tv }
        VideoCategory.MovieTopRated -> seedBriefs.filter { it.mediaType == MediaType.Movie }.sortedByDescending { it.score ?: 0.0 }
        VideoCategory.ChineseMovie -> emptyList()
    }

    private fun seedDetail(brief: VideoBrief): VideoDetail = VideoDetail(
        mediaType = brief.mediaType,
        tmdbId = brief.tmdbId,
        title = brief.title,
        overview = brief.overview,
        posterPath = brief.posterPath,
        backdropPath = brief.backdropPath,
        logoPath = null,
        score = brief.score,
        releaseDate = null,
        year = brief.year,
        runtimeMinutes = null,
        certification = null,
        genres = genreNames(brief.mediaType, brief.genreIds),
        seasons = if (brief.mediaType == MediaType.Tv) listOf(TvSeasonSummary(1, "第 1 季", 0)) else emptyList(),
        numberOfEpisodes = null,
        fromSeed = true,
    )

    private companion object {
        const val TAG = "VideoRepository"
    }
}