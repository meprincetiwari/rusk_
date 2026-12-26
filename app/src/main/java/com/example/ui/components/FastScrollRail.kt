package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material.icons.outlined.KeyboardArrowUp
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt

@Composable
fun FastScrollRail(count: Int, position: Int, onJump: (Int) -> Unit, modifier: Modifier = Modifier) {
    if (count < 2) return
    val jump by rememberUpdatedState(onJump)
    val fraction = (position.toFloat() / (count - 1)).coerceIn(0f, 1f)
    Column(modifier.background(MaterialTheme.colorScheme.surface.copy(alpha = .90f), MaterialTheme.shapes.small),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
        IconButton(onClick = { jump(0) }, modifier = Modifier.size(36.dp)) { Icon(Icons.Outlined.KeyboardArrowUp, "First file") }
        BoxWithConstraints(Modifier.width(36.dp).height(112.dp)
            .semantics { contentDescription = "Drag to scroll files" }
            .pointerInput(count) {
                detectTapGestures { point -> jump((point.y / size.height.coerceAtLeast(1) * (count - 1)).roundToInt().coerceIn(0, count - 1)) }
            }.pointerInput(count) {
                var y = 0f
                fun seek() { jump((y / size.height.coerceAtLeast(1) * (count - 1)).roundToInt().coerceIn(0, count - 1)) }
                detectDragGestures(onDragStart = { y = it.y; seek() }) { change, delta ->
                    change.consume(); y = (y + delta.y).coerceIn(0f, size.height.toFloat()); seek()
                }
            }) {
            Box(Modifier.align(Alignment.Center).width(2.dp).fillMaxHeight().background(MaterialTheme.colorScheme.outlineVariant))
            Box(Modifier.align(Alignment.TopCenter).offset(y = (maxHeight - 20.dp) * fraction)
                .width(8.dp).height(20.dp).background(MaterialTheme.colorScheme.primary, MaterialTheme.shapes.small))
        }
        IconButton(onClick = { jump(count - 1) }, modifier = Modifier.size(36.dp)) { Icon(Icons.Outlined.KeyboardArrowDown, "Last file") }
    }
}
