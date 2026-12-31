package com.wye.orbis.data.audio

/**
 * 音库数据模型：歌曲 / 专辑 / 歌单 / 榜单 / 音源配置 / 歌词。
 * 内置插件与用户导入的音源共用展示模型。
 */
data class MusicTrack(
    val id: String,
    val title: String,
    val artist: String,
    val album: String = "",
    val coverUrl: String? = null,
    val durationMs: Long = 0L,
    val sourceId: String? = null,
    val quality: String = "SQ",
    val rating: Float = 0f,
    val isPlaceholder: Boolean = false,
)

data class MusicPlaylist(
    val id: String,
    val title: String,
    val subtitle: String = "",
    val coverUrl: String? = null,
    val tracks: List<MusicTrack> = emptyList(),
    val isPlaceholder: Boolean = false,
    val rating: Float = 0f,
    val description: String = "",
    val totalTracks: Int = 0,
) {
    val trackCount: Int get() = maxOf(totalTracks, tracks.size)
}

data class MusicChartEntry(
    val rank: Int,
    val track: MusicTrack,
    val change: Int, // >0 上升，<0 下降，0 持平
)

data class MusicChart(
    val id: String,
    val title: String,
    val subtitle: String,
    val entries: List<MusicChartEntry>,
)

data class MusicCategory(
    val id: String,
    val name: String,
    val symbolName: String,
)

data class MusicHome(
    val playlists: List<MusicPlaylist>,
    val dailyTracks: List<MusicTrack>,
    val newTracks: List<MusicTrack>,
    val charts: List<MusicChart>,
    val usingPlaceholder: Boolean,
    val message: String? = null,
)

/**
 * 音源接口定义：名称 / 搜索 / 歌单 / 播放地址 / 歌词。
 * 导入的 JSON 示例（字段值由用户自行填写，自定义源）：
 * {
 *   "name": "我的音源", "version": "1.0.0", "baseUrl": "https://example.com",
 *   "endpoints": {
 *     "search": "/search?q={query}",
 *     "playlists": "/playlists",
 *     "playUrl": "/play?id={id}&quality={quality}",
 *     "lyrics": "/lyrics?id={id}"
 *   }
 * }
 */
data class SourceEndpoints(
    val search: String = "",
    val playlists: String = "",
    val playUrl: String = "",
    val lyrics: String = "",
)

data class MusicSourceConfig(
    val id: String,
    val name: String,
    val version: String,
    val baseUrl: String,
    val endpoints: SourceEndpoints,
    val enabled: Boolean = true,
    val importedAt: Long = 0L,
    val rawJson: String = "",
    val oauth: MusicOAuth? = null,
    val qrLogin: SourceQrEndpoints? = null,
)

/** 歌词行：支持逐字（syllables 非空）与普通 LRC，译文挂在同时间戳的第二行 */
data class LyricSyllable(
    val text: String,
    val startMs: Long,
    val endMs: Long,
)

data class LyricLine(
    val startMs: Long,
    val endMs: Long,
    val text: String,
    val translation: String? = null,
    val syllables: List<LyricSyllable> = emptyList(),
)

data class ParsedLyrics(
    val lines: List<LyricLine>,
    val isWordTimed: Boolean = false,
) {
    val isEmpty: Boolean get() = lines.isEmpty()
}

/** 未导入音源时的占位版式数据：不联网、不编造账号个性化内容，仅用于撑出版式 */
object PlaceholderMusic {
    private val demoTracks: List<MusicTrack> = listOf(
        MusicTrack("demo-1", "夜航西飞", "林间电台", "示例专辑 · 夜航", durationMs = 228_000, quality = "SQ", rating = 4.6f, isPlaceholder = true),
        MusicTrack("demo-2", "风从海上来", "白昼乐队", "示例专辑 · 潮汐", durationMs = 201_000, quality = "HQ", rating = 4.4f, isPlaceholder = true),
        MusicTrack("demo-3", "凌晨四点的街", "许知远", "示例专辑 · 城市", durationMs = 256_000, quality = "SQ", rating = 4.7f, isPlaceholder = true),
        MusicTrack("demo-4", "山与雾", "阿岚", "示例专辑 · 远山", durationMs = 214_000, quality = "SQ", rating = 4.5f, isPlaceholder = true),
        MusicTrack("demo-5", "夏末留声机", "南栀", "示例专辑 · 留声", durationMs = 243_000, quality = "HQ", rating = 4.3f, isPlaceholder = true),
        MusicTrack("demo-6", "雨落长安", "墨色", "示例专辑 · 旧城", durationMs = 189_000, quality = "SQ", rating = 4.2f, isPlaceholder = true),
        MusicTrack("demo-7", "无人之境", "北纬三十度", "示例专辑 · 荒野", durationMs = 271_000, quality = "SQ", rating = 4.8f, isPlaceholder = true),
        MusicTrack("demo-8", "星河入梦", "微光合唱团", "示例专辑 · 夜曲", durationMs = 236_000, quality = "SQ", rating = 4.6f, isPlaceholder = true),
        MusicTrack("demo-9", "旧磁带", "周末先生", "示例专辑 · 回声", durationMs = 198_000, quality = "HQ", rating = 4.1f, isPlaceholder = true),
        MusicTrack("demo-10", "沿海公路", "蓝色信号", "示例专辑 · 公路", durationMs = 252_000, quality = "SQ", rating = 4.5f, isPlaceholder = true),
        MusicTrack("demo-11", "冬日信箱", "陈默", "示例专辑 · 四季", durationMs = 207_000, quality = "SQ", rating = 4.0f, isPlaceholder = true),
        MusicTrack("demo-12", "月球背面", "轨道乐队", "示例专辑 · 引力", durationMs = 264_000, quality = "SQ", rating = 4.7f, isPlaceholder = true),
    )

    private val playlistSpecs = listOf(
        Triple("pl-1", "华语流行精选", "热门单曲 · 示例歌单"),
        Triple("pl-2", "深夜独处", "安静陪伴 · 示例歌单"),
        Triple("pl-3", "通勤路上", "轻快节奏 · 示例歌单"),
        Triple("pl-4", "独立摇滚", "吉他与鼓点 · 示例歌单"),
        Triple("pl-5", "民谣与远方", "木吉他叙事 · 示例歌单"),
        Triple("pl-6", "电子氛围", "合成器与夜色 · 示例歌单"),
    )

    val playlists: List<MusicPlaylist> = playlistSpecs.mapIndexed { index, (id, title, subtitle) ->
        val slice = (0 until 6).map { offset -> demoTracks[(index * 2 + offset) % demoTracks.size] }.distinctBy { it.id }
        MusicPlaylist(
            id = id,
            title = title,
            subtitle = subtitle,
            tracks = slice,
            isPlaceholder = true,
            rating = 4.2f + (index % 4) * 0.2f,
            description = "当前尚未导入音源，本歌单为占位示例版式；导入音源后将显示你导入音源返回的歌单内容。",
        )
    }

    val albums: List<MusicPlaylist> = listOf(
        MusicPlaylist("al-1", "夜航", "林间电台", tracks = demoTracks.take(4), isPlaceholder = true, rating = 4.6f, description = "占位示例专辑，用于展示专辑/歌单详情页版式。"),
        MusicPlaylist("al-2", "潮汐", "白昼乐队", tracks = demoTracks.drop(4).take(4), isPlaceholder = true, rating = 4.4f, description = "占位示例专辑，用于展示专辑/歌单详情页版式。"),
        MusicPlaylist("al-3", "远山", "阿岚", tracks = demoTracks.drop(8).take(4), isPlaceholder = true, rating = 4.5f, description = "占位示例专辑，用于展示专辑/歌单详情页版式。"),
    )

    val allTracks: List<MusicTrack> = demoTracks

    val dailyTracks: List<MusicTrack> = listOf(demoTracks[0], demoTracks[3], demoTracks[6], demoTracks[7], demoTracks[2], demoTracks[9])

    val newTracks: List<MusicTrack> = listOf(demoTracks[11], demoTracks[4], demoTracks[10], demoTracks[5], demoTracks[1])

    val charts: List<MusicChart> = listOf(
        MusicChart(
            id = "chart-hot",
            title = "热门榜",
            subtitle = "站内热度 · 示例数据",
            entries = listOf(
                MusicChartEntry(1, demoTracks[0], 2),
                MusicChartEntry(2, demoTracks[6], 0),
                MusicChartEntry(3, demoTracks[2], -1),
                MusicChartEntry(4, demoTracks[7], 5),
                MusicChartEntry(5, demoTracks[3], -2),
                MusicChartEntry(6, demoTracks[11], 1),
            ),
        ),
        MusicChart(
            id = "chart-new",
            title = "新歌榜",
            subtitle = "近期发行 · 示例数据",
            entries = listOf(
                MusicChartEntry(1, demoTracks[11], 0),
                MusicChartEntry(2, demoTracks[4], 3),
                MusicChartEntry(3, demoTracks[10], -1),
                MusicChartEntry(4, demoTracks[5], 2),
                MusicChartEntry(5, demoTracks[1], 0),
                MusicChartEntry(6, demoTracks[8], -3),
            ),
        ),
        MusicChart(
            id = "chart-indie",
            title = "独立榜",
            subtitle = "编辑精选 · 示例数据",
            entries = listOf(
                MusicChartEntry(1, demoTracks[7], 1),
                MusicChartEntry(2, demoTracks[9], 4),
                MusicChartEntry(3, demoTracks[11], -1),
                MusicChartEntry(4, demoTracks[1], 0),
                MusicChartEntry(5, demoTracks[6], 2),
                MusicChartEntry(6, demoTracks[4], -2),
            ),
        ),
    )

    val hotKeywords: List<String> = listOf("华语流行", "民谣", "摇滚", "电子", "轻音乐", "深夜电台", "通勤", "现场版")

    val categories: List<MusicCategory> = listOf(
        MusicCategory("cat-pop", "流行", "music.note"),
        MusicCategory("cat-rock", "摇滚", "guitars"),
        MusicCategory("cat-folk", "民谣", "music.mic"),
        MusicCategory("cat-electronic", "电子", "waveform"),
        MusicCategory("cat-jazz", "爵士", "music.quarternote.3"),
        MusicCategory("cat-classic", "古典", "pianokeys"),
        MusicCategory("cat-hiphop", "说唱", "mic.fill"),
        MusicCategory("cat-ambient", "氛围", "moon.stars.fill"),
    )

    val home: MusicHome = MusicHome(
        playlists = playlists,
        dailyTracks = dailyTracks,
        newTracks = newTracks,
        charts = charts,
        usingPlaceholder = true,
        message = null,
    )

    fun playlist(id: String): MusicPlaylist? = playlists.firstOrNull { it.id == id } ?: albums.firstOrNull { it.id == id }
    fun album(id: String): MusicPlaylist? = albums.firstOrNull { it.id == id }
    fun track(id: String): MusicTrack? = demoTracks.firstOrNull { it.id == id }
    fun findTrack(id: String): MusicTrack = demoTracks.firstOrNull { it.id == id } ?: demoFallback

    private val demoFallback = demoTracks.first()

    /** 占位示例歌词（仅当歌曲本身为占位示例时用于演示逐字高亮与翻译版式） */
    val demoLyrics: String = """
        [ti:夜航西飞]
        [ar:林间电台]
        [00:00.00]夜航西飞
        [00:02.20]舷窗外是缓慢后退的灯火
        [00:02.20]Lights recede slowly outside the window
        [00:07.40]云层像未寄出的信 叠了又叠
        [00:07.40]Clouds fold like letters never sent
        [00:12.80]我们把沉默调成同一频率
        [00:12.80]We tune our silence to the same frequency
        [00:18.00]穿过夜色 穿过没有名字的城
        [00:18.00]Through the night, through nameless towns
        [00:23.40]风在机翼上写着很轻的诗
        [00:23.40]The wind writes a quiet poem on the wing
        [00:28.80]而我终于学会 和远方道别
        [00:28.80]And I finally learn to say goodbye to the distance
        [00:34.20]如果黎明之前 还能再遇见
        [00:34.20]If we could meet again before dawn
        [00:39.60]就让这首歌 替我说晚安
        [00:39.60]Let this song say goodnight for me
        [00:45.00]夜航西飞 星光落在肩头
        [00:45.00]Flying west by night, starlight on our shoulders
        [00:50.40]所有未完的梦 都还有下一页
        [00:50.40]Every unfinished dream still has another page
        [00:56.00]等天亮以后 记得把窗打开
        [00:56.00]When morning comes, remember to open the window
        [01:01.40]让风带回 我们走过的地方
        [01:01.40]Let the wind bring back where we have been
    """.trimIndent()
}
