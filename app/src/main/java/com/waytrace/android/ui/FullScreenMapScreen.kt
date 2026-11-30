package com.waytrace.android.ui

import android.graphics.RectF
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Checklist
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowLeft
import androidx.compose.material.icons.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.List
import androidx.compose.material.icons.filled.MyLocation
import androidx.compose.material.icons.filled.OpenWith
import androidx.compose.material.icons.filled.Undo
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.waytrace.android.core.ChinaCoord
import com.waytrace.android.core.LatLng
import com.waytrace.android.core.TimeX
import com.waytrace.android.data.Store
import com.waytrace.android.data.TrackChunk
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.Locale
import kotlin.math.max

/** 主题蓝（与 Theme.kt 的 WayBlue 一致） */
internal val MAP_BLUE = Color(0xFF1D6FE0)

/**
 * 全屏地图：浏览态严格只读，编辑态可逐点微调。
 * 对应 iOS v1.4.4 的 `FullScreenDayMapView`。
 */
@Composable
fun FullScreenMapScreen(onBack: () -> Unit, dayMillis: Long = TimeX.dayStart(System.currentTimeMillis())) {
    val haptic = LocalHapticFeedback.current
    val revision by Store.revision.collectAsStateWithLifecycle()
    val dayChunks = remember(revision, dayMillis) { Store.chunksOfDay(dayMillis) }
    val dayStays = remember(revision, dayMillis) { Store.staysOfDay(dayMillis) }

    val chunks = dayChunks

    var isEditing by remember { mutableStateOf(false) }
    var showBrowseDots by remember { mutableStateOf(false) }
    var selected by remember { mutableStateOf<Int?>(null) }
    var dragMode by remember { mutableStateOf(false) }
    var isDragging by remember { mutableStateOf(false) }
    var isOverCancel by remember { mutableStateOf(false) }
    var joystickHeld by remember { mutableStateOf(false) }
    var undoStack by remember { mutableStateOf<List<List<TrackChunk>>>(emptyList()) }
    var listExpanded by remember { mutableStateOf(true) }
    var multiSelect by remember { mutableStateOf(false) }
    var marked by remember { mutableStateOf<Set<Int>>(emptySet()) }
    var focusToken by remember { mutableStateOf(0) }
    var resetToken by remember { mutableStateOf(0) }
    /** 编辑器本次会话里显式删除的整段轨迹；撤销只删这些，不能删后台新录的段 */
    var deletedChunkIds by remember { mutableStateOf<Set<String>>(emptySet()) }

    var mapOrigin by remember { mutableStateOf(Offset.Zero) }
    var cancelRoot by remember { mutableStateOf<Rect?>(null) }
    var pillOrigin by remember { mutableStateOf(Offset.Zero) }
    var suppressTapUntil by remember { mutableStateOf(0L) }

    val bridge = remember { TrackEditBridge() }

    val items = remember(chunks) {
        val out = ArrayList<EditPoint>()
        var global = 0
        chunks.forEachIndexed { chunkIndex, chunk ->
            val points = chunk.points
            for (i in points.indices) {
                val p = points[i]
                val mapPoint = ChinaCoord.toMap(LatLng(p.lat, p.lon))
                out.add(
                    EditPoint(
                        globalIndex = global,
                        chunkIndex = chunkIndex,
                        chunkId = chunk.id,
                        pointIndex = i,
                        point = p,
                        mapLat = mapPoint.lat,
                        mapLon = mapPoint.lon,
                        mode = chunk.mode
                    )
                )
                global += 1
            }
        }
        out
    }

    val runs = remember(items) {
        val out = ArrayList<IntRange>()
        var start = 0
        var currentChunk = items.firstOrNull()?.chunkId
        for ((i, item) in items.withIndex()) {
            if (item.chunkId != currentChunk) {
                if (i > start) out.add(start until i)
                start = i
                currentChunk = item.chunkId
            }
        }
        if (items.size > start) out.add(start until items.size)
        out
    }

    val lines = remember(chunks) {
        chunks.map { chunk ->
            val points = chunk.points
            val step = max(1, points.size / 1800)
            val converted = ArrayList<LatLng>(points.size / step + 1)
            var i = 0
            while (i < points.size) {
                val p = points[i]
                converted.add(ChinaCoord.toMap(LatLng(p.lat, p.lon)))
                i += step
            }
            if (points.isNotEmpty()) {
                val last = points.last()
                val mapped = ChinaCoord.toMap(LatLng(last.lat, last.lon))
                if (converted.lastOrNull() != mapped) converted.add(mapped)
            }
            converted to chunk.mode.argb
        }
    }

    val stayPoints = remember(dayStays) {
        dayStays.map { ChinaCoord.toMap(LatLng(it.lat, it.lon)) }
    }

    // 同步到桥（Overlay 只读这些字段，不触发重组）
    bridge.editable = isEditing
    bridge.dragMode = dragMode && selected != null
    bridge.showsDots = isEditing || showBrowseDots
    bridge.selectedIndex = selected
    bridge.items = items
    bridge.runs = runs
    bridge.lines = lines
    bridge.stayPoints = stayPoints
    bridge.onSelect = { index ->
        selected = index
        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
    }
    bridge.onTapSelect = { index ->
        selected = index
        focusToken += 1
        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
    }
    bridge.onDragStarted = { isDragging = true }
    bridge.onDragFinished = {
        isDragging = false
        joystickHeld = false
    }
    bridge.onOverCancel = { over ->
        if (over != isOverCancel) {
            isOverCancel = over
            haptic.performHapticFeedback(
                if (over) HapticFeedbackType.LongPress else HapticFeedbackType.TextHandleMove
            )
        }
    }
    bridge.onDragEnded = { index, mapCoord, cancelled ->
        isDragging = false
        isOverCancel = false
        joystickHeld = false
        if (!cancelled) {
            commitDrag(
                index = index,
                mapCoord = mapCoord,
                items = items,
                chunks = chunks,
                onSnapshot = { undoStack = (undoStack + listOf(chunks)).takeLast(40) }
            )
            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
        }
    }

    fun deletePoints(grouped: Map<String, Set<Int>>) {
        if (grouped.isEmpty()) return
        undoStack = (undoStack + listOf(chunks)).takeLast(40)
        for ((chunkId, indexes) in grouped) {
            val chunk = chunks.firstOrNull { it.id == chunkId } ?: continue
            val points = chunk.points
            val kept = points.filterIndexed { i, _ -> i !in indexes }
            if (kept.isEmpty()) {
                Store.deleteChunk(chunkId)
                deletedChunkIds = deletedChunkIds + chunkId
            } else if (kept.size != points.size) {
                Store.updateChunkPoints(chunk, kept)
            }
        }
        marked = emptySet()
        multiSelect = false
        selected = null
    }

    fun undo() {
        val snapshot = undoStack.lastOrNull() ?: return
        undoStack = undoStack.dropLast(1)
        // 只回滚本次编辑删掉的段；后台定位期间新增的轨迹段必须保留
        Store.restoreChunkSnapshot(snapshot, deletedChunkIds)
        deletedChunkIds = emptySet()
        selected = null
        marked = emptySet()
        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
    }

    fun step(delta: Int) {
        if (items.isEmpty()) return
        val currentPos = items.indexOfFirst { it.globalIndex == selected }
        val nextPos = if (currentPos < 0) {
            if (delta < 0) items.size - 1 else 0
        } else {
            (currentPos + delta).coerceIn(0, items.size - 1)
        }
        selected = items[nextPos].globalIndex
        focusToken += 1
        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
    }

    fun startEditing() {
        isEditing = true
        dragMode = false
        multiSelect = false
        marked = emptySet()
        selected = null
        listExpanded = true
        isDragging = false
        isOverCancel = false
        deletedChunkIds = emptySet()
    }

    fun finishEditing() {
        isEditing = false
        dragMode = false
        multiSelect = false
        marked = emptySet()
        selected = null
        undoStack = emptyList()
        deletedChunkIds = emptySet()
        isDragging = false
        isOverCancel = false
        joystickHeld = false
    }

    // 没有选中点时「直接拖动」必须自动复位
    LaunchedEffect(selected) {
        if (selected == null) {
            dragMode = false
            isDragging = false
        }
    }

    val cancelInflate = with(androidx.compose.ui.platform.LocalDensity.current) { 10.dp.toPx() }

    LaunchedEffect(cancelRoot, mapOrigin) {
        val rect = cancelRoot
        bridge.cancelZone = if (rect == null) null else RectF(
            rect.left - mapOrigin.x - cancelInflate,
            rect.top - mapOrigin.y - cancelInflate,
            rect.right - mapOrigin.x + cancelInflate,
            rect.bottom - mapOrigin.y + cancelInflate
        )
    }

    val currentItem = items.firstOrNull { it.globalIndex == selected }
    val currentPosition = items.indexOfFirst { it.globalIndex == selected } + 1

    val totalPoints = items.size
    val totalDistance = chunks.sumOf { it.distance }
    val movingMillis = chunks.sumOf { it.duration }
    val averageKmh = if (movingMillis > 0) totalDistance / 1000.0 / (movingMillis / 3_600_000.0) else 0.0
    val maxSpeedKmh = chunks.maxOfOrNull { chunk -> (chunk.points.maxOfOrNull { it.speed } ?: 0.0) * 3.6 } ?: 0.0

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val screenHeight = maxHeight

        Box(modifier = Modifier.fillMaxSize()) {
            TrackEditMapView(
                bridge = bridge,
                modifier = Modifier
                    .fillMaxSize()
                    .onGloballyPositioned { mapOrigin = it.positionInRoot() },
                resetToken = resetToken,
                focusToken = focusToken,
                focusIndex = selected
            )

            // ---------------- 右上角圆形按钮
            Column(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(top = 10.dp, end = 14.dp),
                horizontalAlignment = Alignment.End,
                verticalArrangement = Arrangement.spacedBy(if (isEditing) 12.dp else 9.dp)
            ) {
                if (isEditing) {
                    CircleIconButton(Icons.Filled.Check, "完成", MAP_BLUE) { finishEditing() }
                    // 撤销常驻占位，无历史时置灰，避免按钮消失后误触「完成」
                    CircleIconButton(
                        Icons.Filled.Undo,
                        "撤销",
                        if (undoStack.isEmpty()) Color(0xFF9AA0A6) else MAP_BLUE,
                        enabled = undoStack.isNotEmpty()
                    ) { undo() }
                } else {
                    if (items.isNotEmpty()) {
                        CircleIconButton(Icons.Filled.Edit, "编辑轨迹点", MAP_BLUE) { startEditing() }
                    }
                    CircleIconButton(
                        if (showBrowseDots) Icons.Filled.Visibility else Icons.Filled.VisibilityOff,
                        if (showBrowseDots) "隐藏原始落点" else "显示原始落点",
                        if (showBrowseDots) MAP_BLUE else Color.White
                    ) { showBrowseDots = !showBrowseDots }
                    CircleIconButton(Icons.Filled.MyLocation, "复位全景", Color.White) { resetToken += 1 }
                    CircleIconButton(Icons.Filled.Close, "关闭", Color.White) { onBack() }
                }
            }

            // ---------------- 浏览态 HUD
            if (!isEditing) {
                Column(
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(start = 14.dp, bottom = 16.dp)
                ) {
                    Row(
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.94f))
                            .padding(horizontal = 10.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("停留点 ", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text("${dayStays.size}", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = MAP_BLUE)
                        Text(" 个", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Spacer(Modifier.height(6.dp))
                    Column(
                        modifier = Modifier
                            .clip(RoundedCornerShape(14.dp))
                            .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.94f))
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Row(verticalAlignment = Alignment.Bottom) {
                            Text("当日已记录 ", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text("$totalPoints", fontSize = 16.sp, fontWeight = FontWeight.Bold, color = MAP_BLUE)
                            Text(" 个轨迹点", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Row(verticalAlignment = Alignment.Bottom) {
                            Text("总距离 ", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text(
                                TimeX.distance(totalDistance),
                                fontSize = 15.sp,
                                fontWeight = FontWeight.Bold,
                                color = MAP_BLUE
                            )
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("均速 ", fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text(
                                String.format(Locale.CHINA, "%.1f", averageKmh),
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(" km/h · 最高 ", fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text(
                                String.format(Locale.CHINA, "%.1f", maxSpeedKmh),
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(" km/h", fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }

            // ---------------- 编辑态底部
            if (isEditing) {
                Column(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(horizontal = 12.dp)
                        .padding(bottom = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .onGloballyPositioned { cancelRoot = it.boundsInRoot() }
                    ) {
                        // 导航卡片始终挂在层级里，拖动时只隐藏，避免按钮被移出视图中断手势
                        NavCard(
                            item = currentItem,
                            position = currentPosition,
                            total = items.size,
                            dragMode = dragMode,
                            joystickHeld = joystickHeld,
                            enabled = selected != null,
                            modifier = Modifier
                                .fillMaxWidth()
                                .alpha(if (isDragging) 0f else 1f),
                            onPrev = { step(-1) },
                            onNext = { step(1) },
                            onDelete = {
                                val item = currentItem ?: return@NavCard
                                deletePoints(mapOf(item.chunkId to setOf(item.pointIndex)))
                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            },
                            onFocus = { focusToken += 1 },
                            onClearSelection = {
                                selected = null
                                multiSelect = false
                                marked = emptySet()
                            },
                            pillModifier = Modifier.pointerInput(selected, isEditing) {
                                if (selected == null) return@pointerInput
                                coroutineScope {
                                    awaitEachGesture {
                                        val down = awaitFirstDown(requireUnconsumed = false)
                                        var activated = false
                                        var moved = false
                                        var total = Offset.Zero
                                        val timer = launch {
                                            delay(280)
                                            if (!activated) {
                                                activated = true
                                                joystickHeld = true
                                                isDragging = true
                                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                                selected?.let { bridge.beginJoystick(it) }
                                            }
                                        }
                                        while (true) {
                                            val event = awaitPointerEvent()
                                            val change = event.changes.firstOrNull { it.id == down.id } ?: break
                                            total += change.position - change.previousPosition
                                            if (!activated) {
                                                if (total.getDistance() > 24f) {
                                                    timer.cancel()
                                                    break
                                                }
                                            } else {
                                                if (total.getDistance() > 3f) moved = true
                                                bridge.updateJoystick(total.x, total.y)
                                                val finger = pillOrigin + change.position
                                                val zone = cancelRoot
                                                val over = zone != null && zone.contains(finger)
                                                if (over != isOverCancel) {
                                                    isOverCancel = over
                                                    haptic.performHapticFeedback(
                                                        if (over) HapticFeedbackType.LongPress
                                                        else HapticFeedbackType.TextHandleMove
                                                    )
                                                }
                                                change.consume()
                                            }
                                            if (!change.pressed) break
                                        }
                                        timer.cancel()
                                        if (activated) {
                                            bridge.endJoystick(cancelled = !moved || isOverCancel)
                                            joystickHeld = false
                                            isOverCancel = false
                                            isDragging = false
                                            suppressTapUntil = System.currentTimeMillis() + 450
                                        } else if (!moved && total.getDistance() < 12f) {
                                            // 轻点：切换「地图直接拖动」
                                            if (System.currentTimeMillis() > suppressTapUntil) {
                                                dragMode = !dragMode
                                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                            }
                                        }
                                    }
                                }
                            },
                            onPillPlaced = { pillOrigin = it }
                        )

                        if (isDragging) {
                            CancelCard(over = isOverCancel, modifier = Modifier.matchParentSize())
                        }
                    }

                    if (listExpanded) {
                        PointListPanel(
                            items = items,
                            selected = selected,
                            multiSelect = multiSelect,
                            marked = marked,
                            height = (screenHeight * 0.32f).coerceAtLeast(190.dp),
                            onToggleMulti = {
                                multiSelect = !multiSelect
                                if (!multiSelect) marked = emptySet()
                            },
                            onDeleteMarked = {
                                val grouped = HashMap<String, MutableSet<Int>>()
                                for (index in marked) {
                                    val item = items.firstOrNull { it.globalIndex == index } ?: continue
                                    grouped.getOrPut(item.chunkId) { HashSet() }.add(item.pointIndex)
                                }
                                deletePoints(grouped)
                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            },
                            onToggleMark = { index ->
                                marked = if (index in marked) marked - index else marked + index
                            },
                            onPick = { index ->
                                if (multiSelect) {
                                    marked = if (index in marked) marked - index else marked + index
                                } else {
                                    selected = index
                                    focusToken += 1
                                }
                            },
                            onCollapse = { listExpanded = false }
                        )
                    } else {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(16.dp))
                                .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.95f))
                                .clickable { listExpanded = true }
                                .padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(Icons.Filled.List, contentDescription = null, modifier = Modifier.size(15.dp))
                            Spacer(Modifier.width(8.dp))
                            Text("轨迹点列表", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                            Spacer(Modifier.weight(1f))
                            Text(
                                "$totalPoints 个点",
                                fontSize = 11.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Spacer(Modifier.width(6.dp))
                            Icon(
                                Icons.Filled.KeyboardArrowUp,
                                contentDescription = null,
                                modifier = Modifier.size(15.dp),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        }
    }
}

/** 提交一次拖动：地图坐标（GCJ-02）转回 WGS-84 再入库 */
private fun commitDrag(
    index: Int,
    mapCoord: LatLng,
    items: List<EditPoint>,
    chunks: List<TrackChunk>,
    onSnapshot: () -> Unit
) {
    val item = items.firstOrNull { it.globalIndex == index } ?: return
    val chunk = chunks.firstOrNull { it.id == item.chunkId } ?: return
    val points = chunk.points.toMutableList()
    if (item.pointIndex !in points.indices) return
    val gps = ChinaCoord.toGps(mapCoord)
    val old = points[item.pointIndex]
    points[item.pointIndex] = old.copy(lat = gps.lat, lon = gps.lon)
    onSnapshot()
    Store.updateChunkPoints(chunk, points)
}

@Composable
private fun CircleIconButton(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    tint: Color,
    enabled: Boolean = true,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .size(38.dp)
            .clip(CircleShape)
            .background(Color.Black.copy(alpha = 0.52f))
            .border(0.5.dp, Color.White.copy(alpha = 0.18f), CircleShape)
            .clickable(enabled = enabled) { onClick() }
            .alpha(if (enabled) 1f else 0.4f),
        contentAlignment = Alignment.Center
    ) {
        Icon(icon, contentDescription = label, tint = tint, modifier = Modifier.size(19.dp))
    }
}

@Composable
private fun NavCard(
    item: EditPoint?,
    position: Int,
    total: Int,
    dragMode: Boolean,
    joystickHeld: Boolean,
    enabled: Boolean,
    modifier: Modifier = Modifier,
    onPrev: () -> Unit,
    onNext: () -> Unit,
    onDelete: () -> Unit,
    onFocus: () -> Unit,
    onClearSelection: () -> Unit,
    pillModifier: Modifier,
    onPillPlaced: (Offset) -> Unit
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(18.dp))
            .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.96f))
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(9.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            NavArrow(Icons.Filled.KeyboardArrowLeft, enabled) { onPrev() }
            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(horizontal = 8.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                if (item != null) {
                    Text(
                        "${stampText(item.point.time)}   $position/$total",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        String.format(
                            Locale.CHINA,
                            "%.1f km/h · 海拔 %.1f 米 · ±%d 米",
                            item.point.speed * 3.6,
                            item.point.altitude,
                            Math.round(item.point.accuracy)
                        ),
                        fontSize = 10.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1
                    )
                } else {
                    Text(
                        "轻点地图上的轨迹点开始编辑",
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            NavArrow(Icons.Filled.KeyboardArrowRight, enabled) { onNext() }
        }

        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                modifier = pillModifier
                    .weight(1f)
                    .clip(CircleShape)
                    .background(
                        when {
                            joystickHeld -> MAP_BLUE
                            dragMode -> Color(0xFFFF9500)
                            else -> MaterialTheme.colorScheme.surfaceVariant
                        }
                    )
                    .onGloballyPositioned { onPillPlaced(it.positionInRoot()) }
                    .alpha(if (enabled) 1f else 0.5f)
                    .padding(horizontal = 11.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center
            ) {
                Icon(
                    Icons.Filled.OpenWith,
                    contentDescription = null,
                    modifier = Modifier.size(15.dp),
                    tint = if (joystickHeld || dragMode) Color.White else MaterialTheme.colorScheme.onSurface
                )
                Spacer(Modifier.width(5.dp))
                Text(
                    when {
                        joystickHeld -> "滑动以微调点位"
                        dragMode -> "直接拖动已开启"
                        else -> "按住拖动点位"
                    },
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = if (joystickHeld || dragMode) Color.White else MaterialTheme.colorScheme.onSurface,
                    maxLines = 1
                )
            }

            MiniButton(Icons.Filled.Delete, Color(0xFFFF3B30), enabled) { onDelete() }
            MiniButton(Icons.Filled.MyLocation, MAP_BLUE, enabled) { onFocus() }
            MiniButton(Icons.Filled.Close, MaterialTheme.colorScheme.onSurfaceVariant, enabled) { onClearSelection() }
        }
    }
}

@Composable
private fun NavArrow(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    enabled: Boolean,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .size(34.dp)
            .clip(CircleShape)
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .clickable(enabled = enabled) { onClick() }
            .alpha(if (enabled) 1f else 0.45f),
        contentAlignment = Alignment.Center
    ) {
        Icon(icon, contentDescription = null, modifier = Modifier.size(20.dp))
    }
}

@Composable
private fun MiniButton(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    tint: Color,
    enabled: Boolean,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .size(34.dp)
            .clip(CircleShape)
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .clickable(enabled = enabled) { onClick() }
            .alpha(if (enabled) 1f else 0.45f),
        contentAlignment = Alignment.Center
    ) {
        Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(18.dp))
    }
}

@Composable
private fun CancelCard(over: Boolean, modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(18.dp))
            .background(if (over) Color(0xFFE53935) else Color(0xFFFF9500)),
        contentAlignment = Alignment.Center
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                if (over) "松手取消本次挪动" else "松手后将保存新位置",
                color = Color.White,
                fontSize = 14.sp,
                fontWeight = FontWeight.Bold
            )
            Spacer(Modifier.height(3.dp))
            Text(
                if (over) "松手后点位会恢复到原始位置" else "把手指拖到这张卡片上松手即可取消",
                color = Color.White.copy(alpha = 0.9f),
                fontSize = 10.sp
            )
        }
    }
}

@Composable
private fun PointListPanel(
    items: List<EditPoint>,
    selected: Int?,
    multiSelect: Boolean,
    marked: Set<Int>,
    height: androidx.compose.ui.unit.Dp,
    onToggleMulti: () -> Unit,
    onDeleteMarked: () -> Unit,
    onToggleMark: (Int) -> Unit,
    onPick: (Int) -> Unit,
    onCollapse: () -> Unit
) {
    val listState = rememberLazyListState()
    LaunchedEffect(selected) {
        val index = items.indexOfFirst { it.globalIndex == selected }
        if (index >= 0) listState.animateScrollToItem(index)
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .height(height)
            .clip(RoundedCornerShape(20.dp))
            .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.97f))
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .clickable { onToggleMulti() }
                    .padding(horizontal = 4.dp, vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    if (multiSelect) Icons.Filled.Checklist else Icons.Filled.List,
                    contentDescription = null,
                    modifier = Modifier.size(15.dp),
                    tint = if (multiSelect) MAP_BLUE else MaterialTheme.colorScheme.onSurface
                )
                Spacer(Modifier.width(4.dp))
                Text(
                    if (multiSelect) "取消多选" else "多选",
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = if (multiSelect) MAP_BLUE else MaterialTheme.colorScheme.onSurface
                )
            }

            if (multiSelect) {
                Spacer(Modifier.width(10.dp))
                Text(
                    "删除所选(${marked.size})",
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    color = if (marked.isEmpty()) MaterialTheme.colorScheme.onSurfaceVariant else Color(0xFFFF3B30),
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .clickable(enabled = marked.isNotEmpty()) { onDeleteMarked() }
                        .padding(horizontal = 4.dp, vertical = 2.dp)
                )
            }

            Spacer(Modifier.weight(1f))
            Text("${items.size} 个点", fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.width(8.dp))
            Box(
                modifier = Modifier
                    .size(26.dp)
                    .clip(CircleShape)
                    .clickable { onCollapse() },
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    Icons.Filled.KeyboardArrowDown,
                    contentDescription = "收起",
                    modifier = Modifier.size(18.dp),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        LazyColumn(state = listState, modifier = Modifier.fillMaxWidth()) {
            items(items, key = { it.globalIndex }) { item ->
                val isSelected = item.globalIndex == selected
                val isMarked = item.globalIndex in marked
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(if (isSelected) MAP_BLUE.copy(alpha = 0.12f) else Color.Transparent)
                        .clickable { onPick(item.globalIndex) }
                        .padding(horizontal = 14.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (multiSelect) {
                        Box(
                            modifier = Modifier
                                .size(16.dp)
                                .clip(CircleShape)
                                .background(if (isMarked) Color(0xFFFF3B30) else Color.Transparent)
                                .border(
                                    1.dp,
                                    if (isMarked) Color(0xFFFF3B30) else MaterialTheme.colorScheme.outline,
                                    CircleShape
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            if (isMarked) {
                                Icon(
                                    Icons.Filled.Check,
                                    contentDescription = null,
                                    tint = Color.White,
                                    modifier = Modifier.size(11.dp)
                                )
                            }
                        }
                        Spacer(Modifier.width(8.dp))
                    }
                    Box(
                        modifier = Modifier
                            .size(7.dp)
                            .clip(CircleShape)
                            .background(Color(item.mode.argb))
                    )
                    Spacer(Modifier.width(8.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            "${clockText(item.point.time)}  (${
                                String.format(Locale.US, "%.5f", item.point.lat)
                            }°, ${String.format(Locale.US, "%.5f", item.point.lon)}°)",
                            fontSize = 11.sp,
                            maxLines = 1
                        )
                        Text(
                            String.format(
                                Locale.CHINA,
                                "%.1f km/h · 海拔 %.1f 米 · ±%d 米",
                                item.point.speed * 3.6,
                                item.point.altitude,
                                Math.round(item.point.accuracy)
                            ),
                            fontSize = 10.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1
                        )
                    }
                }
            }
        }
    }
}

private fun clockText(millis: Long): String = TimeX.timeWithSeconds(millis)

private fun stampText(millis: Long): String = TimeX.date(millis) + " " + TimeX.timeWithSeconds(millis)
