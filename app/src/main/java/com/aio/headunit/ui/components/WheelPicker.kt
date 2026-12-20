package com.aio.headunit.ui.components

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.aio.headunit.ui.theme.AudaColors

private val ItemHeight = 44.dp

/**
 * A looping number wheel for 0 until [count]. Scroll to change the value, or tap the
 * highlighted number to type one. [onValueChange] reports the highlighted value.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun WheelPicker(
    initial: Int,
    count: Int,
    onValueChange: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    // Start near the middle of a huge list so it feels endless in both directions.
    val origin = (Int.MAX_VALUE / 2) - (Int.MAX_VALUE / 2) % count
    val state = rememberLazyListState(initialFirstVisibleItemIndex = origin + (initial - 1 + count) % count)
    val itemPx = with(LocalDensity.current) { ItemHeight.toPx() }

    // The row in the middle of the three visible ones, even while still moving.
    val centerIndex by remember {
        derivedStateOf {
            state.firstVisibleItemIndex + 1 + if (state.firstVisibleItemScrollOffset > itemPx / 2) 1 else 0
        }
    }
    LaunchedEffect(state) { snapshotFlow { centerIndex % count }.collect { onValueChange(it) } }

    var editing by remember { mutableStateOf(false) }

    Box(modifier.width(72.dp).height(ItemHeight * 3), contentAlignment = Alignment.Center) {
        Box(
            Modifier
                .fillMaxWidth()
                .height(ItemHeight)
                .clip(RoundedCornerShape(12.dp))
                .background(AudaColors.Surface),
        )
        LazyColumn(
            state = state,
            flingBehavior = rememberSnapFlingBehavior(state),
            modifier = Modifier.height(ItemHeight * 3),
        ) {
            items(Int.MAX_VALUE) { index ->
                val isCenter = index == centerIndex
                Box(
                    Modifier
                        .fillMaxWidth()
                        .height(ItemHeight)
                        .clickable(enabled = isCenter) { editing = true },
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        "%02d".format(index % count),
                        style = MaterialTheme.typography.bodyLarge.copy(fontSize = if (isCenter) 24.sp else 18.sp),
                        color = if (isCenter) AudaColors.Primary else AudaColors.Disabled,
                    )
                }
            }
        }
        if (editing) {
            NumberEntry(
                current = centerIndex % count,
                max = count - 1,
                onDone = { typed ->
                    editing = false
                    if (typed != null) {
                        // Jump by the difference, keeping the loop position.
                        val center = centerIndex
                        state.requestScrollToItem(center + (typed - center % count) - 1)
                    }
                },
            )
        }
    }
}

@Composable
private fun NumberEntry(current: Int, max: Int, onDone: (Int?) -> Unit) {
    var value by remember {
        val text = current.toString()
        mutableStateOf(TextFieldValue(text, selection = TextRange(0, text.length)))
    }
    val focus = remember { FocusRequester() }
    var hadFocus by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { focus.requestFocus() }

    fun commit() = onDone(value.text.toIntOrNull()?.coerceIn(0, max))

    Box(
        Modifier
            .fillMaxWidth()
            .height(ItemHeight)
            .background(AudaColors.SurfaceHigh, RoundedCornerShape(12.dp)),
        contentAlignment = Alignment.Center,
    ) {
        BasicTextField(
            value = value,
            onValueChange = { new ->
                if (new.text.length <= 2 && new.text.all { it.isDigit() }) value = new
            },
            singleLine = true,
            textStyle = TextStyle(color = AudaColors.Primary, fontSize = 24.sp, textAlign = TextAlign.Center),
            cursorBrush = SolidColor(AudaColors.Primary),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { commit() }),
            modifier = Modifier
                .width(56.dp)
                .focusRequester(focus)
                .onFocusChanged {
                    if (it.isFocused) hadFocus = true else if (hadFocus) commit()
                },
        )
    }
}
