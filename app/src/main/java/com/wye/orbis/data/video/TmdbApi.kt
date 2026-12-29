package com.wye.orbis.data.video

import com.google.gson.annotations.SerializedName
import retrofit2.http.GET
import retrofit2.http.Header
import retrofit2.http.Path
import retrofit2.http.Query

/**
 * TMDB v3 接口（相对路径）。
 * baseUrl 运行时由 VideoSourceConfig 决定：
 * - 默认免 key 代理：https://tmdb.quswer.com/（路径不带 /3）
 * - 官方：https://api.tmdb.org/3/（开启官方模式并填 Key 后生效）
 */
interface TmdbApi {

    @GET("trending/all/day")
    suspend fun trendingDay(
        @Query("language") language: String = "zh-CN",
        @Query("page") page: Int = 1,
        @Query("api_key") apiKey: String? = null,
        @Header("Authorization") authorization: String? = null,
    ): TmdbListResponse

    @GET("movie/popular")
    suspend fun moviePopular(
        @Query("language") language: String = "zh-CN",
        @Query("page") page: Int = 1,
        @Query("api_key") apiKey: String? = null,
        @Header("Authorization") authorization: String? = null,
    ): TmdbListResponse

    @GET("tv/popular")
    suspend fun tvPopular(
        @Query("language") language: String = "zh-CN",
        @Query("page") page: Int = 1,
        @Query("api_key") apiKey: String? = null,
        @Header("Authorization") authorization: String? = null,
    ): TmdbListResponse

    @GET("movie/top_rated")
    suspend fun movieTopRated(
        @Query("language") language: String = "zh-CN",
        @Query("page") page: Int = 1,
        @Query("api_key") apiKey: String? = null,
        @Header("Authorization") authorization: String? = null,
    ): TmdbListResponse

    @GET("discover/movie")
    suspend fun discoverMovie(
        @Query("with_original_language") originalLanguage: String? = null,
        @Query("with_genres") withGenres: Int? = null,
        @Query("primary_release_year") year: Int? = null,
        @Query("sort_by") sortBy: String = "popularity.desc",
        @Query("vote_count.gte") voteCountGte: Int? = null,
        @Query("language") language: String = "zh-CN",
        @Query("page") page: Int = 1,
        @Query("api_key") apiKey: String? = null,
        @Header("Authorization") authorization: String? = null,
    ): TmdbListResponse

    @GET("discover/tv")
    suspend fun discoverTv(
        @Query("with_genres") withGenres: Int? = null,
        @Query("first_air_date_year") year: Int? = null,
        @Query("sort_by") sortBy: String = "popularity.desc",
        @Query("vote_count.gte") voteCountGte: Int? = null,
        @Query("language") language: String = "zh-CN",
        @Query("page") page: Int = 1,
        @Query("api_key") apiKey: String? = null,
        @Header("Authorization") authorization: String? = null,
    ): TmdbListResponse

    @GET("search/multi")
    suspend fun searchMulti(
        @Query("query") query: String,
        @Query("language") language: String = "zh-CN",
        @Query("include_adult") includeAdult: Boolean = false,
        @Query("page") page: Int = 1,
        @Query("api_key") apiKey: String? = null,
        @Header("Authorization") authorization: String? = null,
    ): TmdbListResponse

    @GET("movie/{id}")
    suspend fun movieDetail(
        @Path("id") id: Int,
        @Query("language") language: String = "zh-CN",
        @Query("append_to_response") appendToResponse: String = "images,release_dates,credits,similar",
        @Query("include_image_language") includeImageLanguage: String = "zh,en,null",
        @Query("api_key") apiKey: String? = null,
        @Header("Authorization") authorization: String? = null,
    ): TmdbDetail

    @GET("tv/{id}")
    suspend fun tvDetail(
        @Path("id") id: Int,
        @Query("language") language: String = "zh-CN",
        @Query("append_to_response") appendToResponse: String = "images,content_ratings,credits,similar,external_ids",
        @Query("include_image_language") includeImageLanguage: String = "zh,en,null",
        @Query("api_key") apiKey: String? = null,
        @Header("Authorization") authorization: String? = null,
    ): TmdbDetail

    @GET("tv/{id}/season/{seasonNumber}")
    suspend fun tvSeason(
        @Path("id") id: Int,
        @Path("seasonNumber") seasonNumber: Int,
        @Query("language") language: String = "zh-CN",
        @Query("api_key") apiKey: String? = null,
        @Header("Authorization") authorization: String? = null,
    ): TmdbSeasonDetail
}

/* ------------------------------ 网络 DTO（Gson） ------------------------------ */

data class TmdbListResponse(
    @SerializedName("results") val results: List<TmdbItem>? = null,
    @SerializedName("page") val page: Int? = null,
    @SerializedName("total_pages") val totalPages: Int? = null,
)

data class TmdbItem(
    @SerializedName("id") val id: Int? = null,
    @SerializedName("media_type") val mediaType: String? = null,
    @SerializedName("title") val title: String? = null,
    @SerializedName("name") val name: String? = null,
    @SerializedName("original_title") val originalTitle: String? = null,
    @SerializedName("original_name") val originalName: String? = null,
    @SerializedName("poster_path") val posterPath: String? = null,
    @SerializedName("backdrop_path") val backdropPath: String? = null,
    @SerializedName("overview") val overview: String? = null,
    @SerializedName("vote_average") val voteAverage: Double? = null,
    @SerializedName("release_date") val releaseDate: String? = null,
    @SerializedName("first_air_date") val firstAirDate: String? = null,
    @SerializedName("genre_ids") val genreIds: List<Int>? = null,
)

data class TmdbDetail(
    @SerializedName("id") val id: Int? = null,
    @SerializedName("title") val title: String? = null,
    @SerializedName("name") val name: String? = null,
    @SerializedName("overview") val overview: String? = null,
    @SerializedName("poster_path") val posterPath: String? = null,
    @SerializedName("backdrop_path") val backdropPath: String? = null,
    @SerializedName("vote_average") val voteAverage: Double? = null,
    @SerializedName("release_date") val releaseDate: String? = null,
    @SerializedName("first_air_date") val firstAirDate: String? = null,
    @SerializedName("runtime") val runtime: Int? = null,
    @SerializedName("episode_run_time") val episodeRunTime: List<Int>? = null,
    @SerializedName("genres") val genres: List<TmdbGenre>? = null,
    @SerializedName("number_of_seasons") val numberOfSeasons: Int? = null,
    @SerializedName("number_of_episodes") val numberOfEpisodes: Int? = null,
    @SerializedName("seasons") val seasons: List<TmdbSeason>? = null,
    @SerializedName("original_language") val originalLanguage: String? = null,
    @SerializedName("images") val images: TmdbImages? = null,
    @SerializedName("release_dates") val releaseDates: TmdbReleaseDates? = null,
    @SerializedName("content_ratings") val contentRatings: TmdbContentRatings? = null,
    @SerializedName("credits") val credits: TmdbCredits? = null,
    @SerializedName("imdb_id") val imdbId: String? = null,
    @SerializedName("external_ids") val externalIds: TmdbExternalIds? = null,
    @SerializedName("similar") val similar: TmdbListResponse? = null,
)

data class TmdbExternalIds(
    @SerializedName("imdb_id") val imdbId: String? = null,
)

data class TmdbGenre(
    @SerializedName("id") val id: Int? = null,
    @SerializedName("name") val name: String? = null,
)

data class TmdbSeason(
    @SerializedName("id") val id: Int? = null,
    @SerializedName("name") val name: String? = null,
    @SerializedName("season_number") val seasonNumber: Int? = null,
    @SerializedName("episode_count") val episodeCount: Int? = null,
    @SerializedName("poster_path") val posterPath: String? = null,
    @SerializedName("air_date") val airDate: String? = null,
)

data class TmdbImages(
    @SerializedName("logos") val logos: List<TmdbImage>? = null,
)

data class TmdbImage(
    @SerializedName("file_path") val filePath: String? = null,
    @SerializedName("iso_639_1") val language: String? = null,
    @SerializedName("vote_average") val voteAverage: Double? = null,
)

data class TmdbReleaseDates(
    @SerializedName("results") val results: List<TmdbReleaseDateCountry>? = null,
)

data class TmdbReleaseDateCountry(
    @SerializedName("iso_3166_1") val country: String? = null,
    @SerializedName("release_dates") val releaseDates: List<TmdbReleaseDate>? = null,
)

data class TmdbReleaseDate(
    @SerializedName("certification") val certification: String? = null,
    @SerializedName("type") val type: Int? = null,
)

data class TmdbContentRatings(
    @SerializedName("results") val results: List<TmdbContentRating>? = null,
)

data class TmdbContentRating(
    @SerializedName("iso_3166_1") val country: String? = null,
    @SerializedName("rating") val rating: String? = null,
)

data class TmdbCredits(
    @SerializedName("cast") val cast: List<TmdbCast>? = null,
    @SerializedName("crew") val crew: List<TmdbCrew>? = null,
)

data class TmdbCast(
    @SerializedName("name") val name: String? = null,
    @SerializedName("character") val character: String? = null,
    @SerializedName("profile_path") val profilePath: String? = null,
)

data class TmdbCrew(
    @SerializedName("name") val name: String? = null,
    @SerializedName("job") val job: String? = null,
)

data class TmdbSeasonDetail(
    @SerializedName("episodes") val episodes: List<TmdbEpisode>? = null,
    @SerializedName("name") val name: String? = null,
    @SerializedName("season_number") val seasonNumber: Int? = null,
    @SerializedName("overview") val overview: String? = null,
    @SerializedName("poster_path") val posterPath: String? = null,
)

data class TmdbEpisode(
    @SerializedName("id") val id: Int? = null,
    @SerializedName("episode_number") val episodeNumber: Int? = null,
    @SerializedName("season_number") val seasonNumber: Int? = null,
    @SerializedName("name") val name: String? = null,
    @SerializedName("overview") val overview: String? = null,
    @SerializedName("still_path") val stillPath: String? = null,
    @SerializedName("air_date") val airDate: String? = null,
    @SerializedName("runtime") val runtime: Int? = null,
    @SerializedName("vote_average") val voteAverage: Double? = null,
)