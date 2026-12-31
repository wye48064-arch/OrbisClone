package com.wye.orbis.plugin

import android.content.Context
import android.os.Process
import com.google.gson.JsonObject
import com.ljyh.mei.initializeMeiloXAppContext
import com.ljyh.mei.source.api.*
import com.ljyh.mei.source.core.ProviderRegistry
import com.ljyh.mei.source.core.SourceFeatureClient
import com.ljyh.mei.source.core.BoundSourceFeatures
import com.ljyh.mei.source.core.SourceFeatureExecutor
import com.ljyh.mei.source.core.SourcePreferences
import com.ljyh.mei.source.core.SourceRouter
import com.ljyh.mei.source.platform.SourcePlatformEffects
import com.ljyh.mei.source.script.BundledSourceProvisioner
import com.ljyh.mei.source.script.ScriptPluginManager
import com.ljyh.mei.source.script.ScriptRuntime
import com.ljyh.mei.source.script.SourceArtworkRegistry
import com.ljyh.mei.source.script.SourceArtworkStore
import com.ljyh.mei.source.script.InstalledPlugin
import com.ljyh.mei.source.update.CompatibilityMarket
import com.ljyh.mei.source.update.SourceMarketTransport
import com.ljyh.mei.source.update.SourceUpdateManager
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.TimeoutCancellationException
import timber.log.Timber

/**
 * MeiloX .meisource 宿主装配单例（挂在 AppContainer，首次进入音库/音源管理时懒加载）。
 *
 * 性能与稳定约束：
 * - 不在 Application.onCreate 主线程同步解压/加载脚本；所有加载都在 IO 协程；
 * - QuickJS 脚本执行在 :source_sandbox 隔离进程，主进程只通过 AIDL 通信；
 * - ensureStarted 只执行一次（Mutex 幂等），即使失败也会 completeInitialization，杜绝任何调用方永久挂起；
 * - 所有网络/原生 SDK 调用限定超时，CancellationException 原样上抛，原生 UnsatisfiedLinkError 等 Throwable 兜底。
 */
class OrbisPluginHost(private val context: Context) {
    private val appContext = context.applicationContext

    init {
        check(!Process.isIsolated()) { "Plugin host must run in main process" }
        initializeMeiloXAppContext(appContext)
    }

    val registry: ProviderRegistry = ProviderRegistry(emptyList(), startupPending = true)
    val runtime: ScriptRuntime = ScriptRuntime(appContext)
    val platformEffects: SourcePlatformEffects = SourcePlatformEffects(appContext, registry)
    private val artworkStore: SourceArtworkStore = SourceArtworkStore(appContext, registry)
    val router: SourceRouter = SourceRouter(registry)
    private val featureExecutor: SourceFeatureExecutor = SourceFeatureExecutor(router)
    val pluginManager: ScriptPluginManager = ScriptPluginManager(
        context = appContext,
        registry = registry,
        runtime = runtime,
        featureExecutor = featureExecutor,
        platformEffects = platformEffects,
        artworkStore = artworkStore,
    )
    val featureClient: SourceFeatureClient = SourceFeatureClient(
        router, featureExecutor, SourcePreferences(appContext), platformEffects,
    )
    val compatibilityMarket: CompatibilityMarket = CompatibilityMarket(appContext)
    val updateManager: SourceUpdateManager = SourceUpdateManager(
        appContext, pluginManager, registry, SourceMarketTransport(), compatibilityMarket,
    )

    val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    val installed: StateFlow<List<InstalledPlugin>> = pluginManager.installed
    val providers: StateFlow<List<MusicProvider>> = registry.providers
    val startupError: StateFlow<String?> = pluginManager.startupError
    val runtimeSupported: Boolean get() = pluginManager.runtimeSupported

    private val _loading = MutableStateFlow(false)
    val loading: StateFlow<Boolean> = _loading.asStateFlow()
    private val _ready = MutableStateFlow(false)
    val ready: StateFlow<Boolean> = _ready.asStateFlow()

    private val startMutex = Mutex()
    private val startRequested = java.util.concurrent.atomic.AtomicBoolean(false)

    init {
        SourceArtworkRegistry.attach(artworkStore)
    }

    /** 非阻塞触发一次后台加载（进入音库/音源管理时调用）。 */
    fun ensureStartedAsync() {
        if (_ready.value) return
        if (startRequested.compareAndSet(false, true)) {
            scope.launch(Dispatchers.IO) {
                val ok = runCatching { ensureStarted() }.getOrDefault(false)
                if (!ok) startRequested.set(false)
            }
        }
    }

    /** 挂起直到首次加载完成；多次并发调用只会真正执行一次。 */
    suspend fun ensureStarted(timeoutMs: Long = 45_000L): Boolean {
        if (_ready.value) return true
        return withContext(Dispatchers.IO) {
            startMutex.withLock {
                if (_ready.value) return@withContext true
                _loading.value = true
                try {
                    val finished = runCatching {
                        withTimeout(timeoutMs) { pluginManager.loadInstalled() }
                        true
                    }.getOrElse { error ->
                        if (error is CancellationException && error !is TimeoutCancellationException) throw error
                        Timber.tag("OrbisPluginHost").w("Plugin load failed or timed out: ${error.javaClass.simpleName}")
                        false
                    }
                    if (!finished) {
                        runCatching { registry.completeInitialization() }
                    }
                    // 只有真正加载完成才置 ready=true；失败/超时不置 true，否则后续 ensureStarted 永远直接返回成功
                    _ready.value = finished
                    finished
                } catch (cancelled: CancellationException) {
                    runCatching { registry.completeInitialization() }
                    throw cancelled
                } catch (t: Throwable) {
                    Timber.tag("OrbisPluginHost").e(t, "Plugin host init error")
                    runCatching { registry.completeInitialization() }
                    false
                } finally {
                    _loading.value = false
                    if (!_ready.value) startRequested.set(false)
                }
            }
        }
    }

    /** 绑定某个 provider（注意：SourceFeatureClient.bind 要传 provider.id 而不是 instanceId）。 */
    suspend fun featuresFor(provider: MusicProvider, scopeId: String = "orbis-audio"): BoundSourceFeatures =
        featureClient.bind(provider.id, scopeId, handler = platformEffects, expectedProvider = provider)

    internal fun findProviderByInstance(instanceIdValue: String): com.ljyh.mei.source.script.ScriptMusicProvider? {
        val found = registry.instance(ProviderInstanceId(instanceIdValue))
        return found as? com.ljyh.mei.source.script.ScriptMusicProvider
    }

    suspend fun accountOf(provider: MusicProvider): SourceAccount? = withContext(Dispatchers.IO) {
        val cap = provider as? AccountCapability ?: return@withContext null
        try {
            withTimeout(12_000L) { cap.account() }
        } catch (timeout: kotlinx.coroutines.TimeoutCancellationException) {
            if (kotlinx.coroutines.currentCoroutineContext()[kotlinx.coroutines.Job]?.isActive == false) throw timeout
            null
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Throwable) {
            null
        }
    }
}
