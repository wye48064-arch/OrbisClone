package com.wye.orbis.ui.components.liquid

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import com.wye.orbis.ui.components.frostedScroll
import com.wye.orbis.ui.theme.PureBlack
import kotlinx.coroutines.flow.collectLatest
import kotlin.math.PI
import kotlin.math.floor

/**
 * Ported from MeiloX's `MeiloXNavigationScrollState` and `BottomNavigationViewport`
 * (MeiloX, GPL-3.0-only) — Glasmio scroll-away driver with interior reveal:
 * - 64 dp forward consumed travel compacts into Glasmio's native compact control;
 * - 64 dp reverse travel inside the page (or reaching the list top) expands again;
 * - fling/deceleration phases and viewport idle complete the gesture and snap to an endpoint;
 * - independent 5% hint spring drives `glasmioNavigationScrollHint`;
 * - non-scrollable surfaces (e.g. Home's book orbit pager) have rangePx = 0 and never trigger compact.
 */
internal interface BottomNavigationViewport {
    val rangePx: Float
    val distanceToStartPx: Float
    val atStart: Boolean
    val atEnd: Boolean
    val isScrolling: Boolean
}

private class LazyListViewportAdapter(private val state: LazyListState) : BottomNavigationViewport {
    override val rangePx: Float get() {
        if (!state.canScrollForward && !state.canScrollBackward) return 0f
        val total = state.layoutInfo.totalItemsCount
        val avg = state.layoutInfo.visibleItemsInfo.map { it.size }.average().takeIf { !it.isNaN() } ?: 1.0
        return (total * avg.coerceAtLeast(1.0)).coerceAtLeast(0.0).toFloat()
    }
    override val distanceToStartPx: Float get() = if (state.canScrollBackward) Float.POSITIVE_INFINITY else 0f
    override val atStart: Boolean get() = !state.canScrollBackward
    override val atEnd: Boolean get() = !state.canScrollForward
    override val isScrolling: Boolean get() = state.isScrollInProgress
}

private class LazyGridViewportAdapter(private val state: LazyGridState) : BottomNavigationViewport {
    override val rangePx: Float get() {
        val info = state.layoutInfo
        if (!state.canScrollForward && !state.canScrollBackward) return 0f
        val avg = info.visibleItemsInfo.map { it.size.height }.average().takeIf { !it.isNaN() } ?: 1.0
        return (info.totalItemsCount * avg.coerceAtLeast(1.0)).coerceAtLeast(0.0).toFloat()
    }
    override val distanceToStartPx: Float get() = if (state.canScrollBackward) Float.POSITIVE_INFINITY else 0f
    override val atStart: Boolean get() = !state.canScrollBackward
    override val atEnd: Boolean get() = !state.canScrollForward
    override val isScrolling: Boolean get() = state.isScrollInProgress
}

private class ScrollStateViewportAdapter(private val state: ScrollState) : BottomNavigationViewport {
    override val rangePx: Float get() = state.maxValue.toFloat()
    override val distanceToStartPx: Float get() = state.value.toFloat()
    override val atStart: Boolean get() = !state.canScrollBackward
    override val atEnd: Boolean get() = !state.canScrollForward
    override val isScrolling: Boolean get() = state.isScrollInProgress
}

@Stable
internal class OrbisBottomBarScrollState internal constructor(initialCompact: Boolean) {
    var compactTarget by mutableStateOf(initialCompact)
        private set
    internal var compactAnimation: State<Float> = mutableFloatStateOf(if (initialCompact) 1f else 0f)
    val compactProgress: State<Float> = object : State<Float> {
        override val value: Float get() = compactAnimation.value
    }
    internal var scrollHintAnimation: State<Float> = mutableFloatStateOf(0f)
    val scrollHintProgress: State<Float> = object : State<Float> {
        override val value: Float get() = scrollHintAnimation.value
    }

    internal var progress by mutableFloatStateOf(if (initialCompact) 1f else 0f)
        private set
    internal var isTracking by mutableStateOf(false)
        private set
    private var phase = Inactive
    private var initialProgress = progress
    private var userSession = false
    private var decelerating = false
    private var crossesStart = false
    private var reverseDistancePx = 0f
    private var enabled = true
    private var activeDistancePx = 64f
    private var minimumRangePx = 96f
    private var scrollableRangePx: () -> Float = { 0f }
    private var distanceToStartPx: () -> Float = { Float.POSITIVE_INFINITY }
    private var atStart: () -> Boolean = { true }
    private var atEnd: () -> Boolean = { true }
    private var viewportProvider: () -> BottomNavigationViewport? = { null }

    val nestedScrollConnection: NestedScrollConnection = object : NestedScrollConnection {
        override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
            if (!enabled || available.y == 0f) return Offset.Zero
            if (source == NestedScrollSource.UserInput && !isTracking) {
                beginDrag()
            }
            if (!accepts(source)) return Offset.Zero
            // real start crossing is measured by available.y after consumption in onPostScroll
            crossesStart = false
            return Offset.Zero
        }

        override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
            if (!enabled || !accepts(source)) return Offset.Zero
            val actualReachedStart = consumed.y > 0f && available.y > 0f
            if ((crossesStart || (available.y > 0f && atStart())) && compactTarget) {
                setEndpoint(compact = false)
                phase = Inactive
            } else if (phase == AwaitingActivation && progress != 0f && available.y < 0f && consumed.y < 0f) {
                setEndpoint(compact = false)
                phase = Inactive
            } else {
                advance(-consumed.y, actualReachedStart)
            }
            crossesStart = false
            return Offset.Zero
        }

        override suspend fun onPreFling(available: Velocity): Velocity {
            if (userSession) {
                isTracking = false
                decelerating = available.y != 0f
                if (!decelerating) onViewportIdle()
            }
            return Velocity.Zero
        }

        override suspend fun onPostFling(consumed: Velocity, available: Velocity): Velocity {
            if (!isTracking) finishGesture()
            return Velocity.Zero
        }
    }

    fun expand() {
        setEndpoint(compact = false)
        phase = Inactive
    }

    internal fun bind(
        enabled: Boolean,
        activeDistancePx: Float,
        viewportProvider: () -> BottomNavigationViewport?,
    ) {
        this.viewportProvider = viewportProvider
        this.enabled = enabled
        this.activeDistancePx = activeDistancePx
        minimumRangePx = activeDistancePx * 1.5f
        scrollableRangePx = { viewportProvider()?.rangePx?.takeIf { r -> r > 0f } ?: Float.MAX_VALUE }
        distanceToStartPx = { viewportProvider()?.distanceToStartPx ?: Float.POSITIVE_INFINITY }
        atStart = { viewportProvider()?.atStart ?: true }
        atEnd = { viewportProvider()?.atEnd ?: true }
    }

    internal fun updateEnabled(enabled: Boolean, hasViewport: Boolean) {
        this.enabled = enabled
        if (!this.enabled) finishGesture()
    }

    private fun accepts(source: NestedScrollSource): Boolean = userSession &&
        (source == NestedScrollSource.UserInput || decelerating)

    private fun beginDrag() {
        userSession = true
        isTracking = true
        decelerating = false
        phase = AwaitingActivation
        initialProgress = progress
        crossesStart = false
        reverseDistancePx = 0f
    }

    internal fun onViewportIdle() {
        finishGesture()
    }

    internal fun finishGesture() {
        if (!userSession) return
        userSession = false
        isTracking = false
        decelerating = false
        phase = Inactive
        crossesStart = false
        setEndpoint(floor(progress) == 1f)
    }

    private fun setEndpoint(compact: Boolean) {
        progress = if (compact) 1f else 0f
        compactTarget = compact
        reverseDistancePx = 0f
    }

    private fun advance(signedDelta: Float, reachedStart: Boolean = false) {
        if (signedDelta == 0f) return
        if (compactTarget) {
            // Interior reveal uses consumed viewport distance; opposing motion cancels small changes.
            reverseDistancePx = (reverseDistancePx - signedDelta).coerceAtLeast(0f)
            if (reverseDistancePx >= activeDistancePx || (signedDelta < 0f && (reachedStart || atStart()))) {
                setEndpoint(compact = false)
                phase = Inactive
            }
            return
        }
        if (phase == Inactive) return
        if (phase == AwaitingActivation) {
            val range = scrollableRangePx()
            // Only reject genuinely tiny containers; unknown/unregistered ranges still allow real consumed scroll.
            if (signedDelta < 0f || (range.isFinite() && range < minimumRangePx)) return
            phase = Active
            initialProgress = progress
        }
        if ((reachedStart || (atStart() && reachedStart)) && signedDelta < 0f) {
            setEndpoint(compact = false)
            phase = Inactive
        } else if (progress != 1f) {
            progress = (progress + signedDelta / activeDistancePx).coerceIn(.01f, 1f)
            if (progress >= 1f) {
                setEndpoint(compact = true)
                phase = Inactive
            }
        }
    }

    companion object {
        private const val Inactive = 0
        private const val AwaitingActivation = 1
        private const val Active = 2
        val Saver = Saver<OrbisBottomBarScrollState, Boolean>(
            save = { it.compactTarget },
            restore = { OrbisBottomBarScrollState(it) },
        )
    }
}

internal fun nativeNavigationSpring(response: Float) = spring<Float>(
    dampingRatio = .8f,
    stiffness = ((2.0 * PI / response) * (2.0 * PI / response)).toFloat(),
    visibilityThreshold = .0001f,
)

/**
 * Root-owned scroll link shared by all tabs. Attach `rootConnection` ONCE on the root container
 * (`Modifier.nestedScroll(barLink.rootConnection)`), so every descendant LazyColumn / LazyGrid / Scrollable
 * reports nested scroll to the same MeiloX state machine, including fling deceleration.
 */
@Stable
class OrbisBarScrollLink internal constructor(internal val driver: OrbisBottomBarScrollState) : NestedScrollConnection {
    internal val viewports = mutableStateMapOf<String, BottomNavigationViewport>()
    internal var activeScope by mutableStateOf<String?>(null)
    internal var featureEnabled by mutableStateOf(true)

    val compact: Boolean get() = driver.compactTarget
    val compactProgress: State<Float> get() = driver.compactProgress
    val hintProgress: State<Float> get() = driver.scrollHintProgress

    fun expand() = driver.expand()

    // Kept as a no-op NestedScrollConnection so legacy `.nestedScroll(barLink)` modifiers do not
    // double-dispatch events; the real connection is attached once at the root via rootConnection.
    internal val rootConnection: NestedScrollConnection get() = driver.nestedScrollConnection

    internal fun registerViewport(scope: String, key: Any, viewport: BottomNavigationViewport) {
        viewports["$scope@${System.identityHashCode(key)}"] = viewport
    }

    internal fun unregisterViewport(scope: String, key: Any) {
        viewports.remove("$scope@${System.identityHashCode(key)}")
    }

    internal fun currentViewport(): BottomNavigationViewport? {
        val scope = activeScope ?: return null
        val prefix = "$scope@"
        return viewports.entries.lastOrNull { it.key.startsWith(prefix) && it.value.isScrolling }?.value
            ?: viewports.entries.lastOrNull { it.key.startsWith(prefix) }?.value
    }
}

@Composable
fun rememberOrbisBarScrollLink(): OrbisBarScrollLink {
    val driver = rememberSaveable(saver = OrbisBottomBarScrollState.Saver) {
        OrbisBottomBarScrollState(initialCompact = false)
    }
    val link = remember(driver) { OrbisBarScrollLink(driver) }
    val activeDistancePx = with(LocalDensity.current) { 64.dp.toPx() }
    SideEffect {
        driver.bind(
            enabled = link.featureEnabled,
            activeDistancePx = activeDistancePx,
            viewportProvider = { link.currentViewport() },
        )
    }
    LaunchedEffect(driver, link) {
        snapshotFlow { Triple(link.featureEnabled, link.activeScope, link.currentViewport()) }.collectLatest { (enabled, _, viewport) ->
            driver.updateEnabled(enabled, viewport != null)
            driver.finishGesture()
            if (viewport != null) {
                snapshotFlow { viewport.isScrolling }.collect { scrolling ->
                    if (!scrolling) driver.onViewportIdle()
                }
            }
        }
    }
    driver.compactAnimation = animateFloatAsState(
        targetValue = if (driver.compactTarget) 1f else 0f,
        animationSpec = nativeNavigationSpring(response = .3f),
        label = "OrbisNavigationCompact",
    )
    val interior = driver.progress > 0f && driver.progress < 1f
    driver.scrollHintAnimation = animateFloatAsState(
        targetValue = if (interior) driver.progress else 0f,
        animationSpec = nativeNavigationSpring(
            response = if (!interior) .3f else if (driver.isTracking) .1f else .5f,
        ),
        label = "OrbisNavigationScrollHint",
    )
    return link
}

@Composable
fun rememberOrbisPageScrollState(link: OrbisBarScrollLink): ScrollState = rememberScrollState()

@Composable
fun Modifier.orbisBarViewport(link: OrbisBarScrollLink, scope: String, state: LazyListState): Modifier {
    val adapter = remember(state) { LazyListViewportAdapter(state) }
    androidx.compose.runtime.DisposableEffect(link, scope, state) {
        link.registerViewport(scope, state, adapter)
        onDispose { link.unregisterViewport(scope, state) }
    }
    return this
}

@Composable
fun Modifier.orbisBarViewport(link: OrbisBarScrollLink, scope: String, state: LazyGridState): Modifier {
    val adapter = remember(state) { LazyGridViewportAdapter(state) }
    androidx.compose.runtime.DisposableEffect(link, scope, state) {
        link.registerViewport(scope, state, adapter)
        onDispose { link.unregisterViewport(scope, state) }
    }
    return this
}

@Composable
fun Modifier.orbisBarViewport(link: OrbisBarScrollLink, scope: String, state: ScrollState): Modifier {
    val adapter = remember(state) { ScrollStateViewportAdapter(state) }
    androidx.compose.runtime.DisposableEffect(link, scope, state) {
        link.registerViewport(scope, state, adapter)
        onDispose { link.unregisterViewport(scope, state) }
    }
    return this
}

@Composable
fun Modifier.orbisBarScroll(link: OrbisBarScrollLink, scrollState: ScrollState): Modifier =
    nestedScroll(link).frostedScroll(scrollState)

@Composable
fun OrbisScrollablePage(
    barLink: OrbisBarScrollLink,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    val scrollState = rememberOrbisPageScrollState(barLink)
    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .background(PureBlack),
    ) {
        val skeletonFillerHeight = maxHeight + 120.dp
        Column(
            modifier = Modifier
                .fillMaxSize()
                .then(Modifier.orbisBarViewport(barLink, "page", scrollState))
                .orbisBarScroll(barLink, scrollState),
        ) {
            content()
            Spacer(Modifier.height(skeletonFillerHeight))
        }
    }
}
