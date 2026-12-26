@file:OptIn(ExperimentalMaterial3Api::class)

package com.neveloopp.mochat.ui.kit

import android.graphics.Bitmap
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.neveloopp.mochat.data.Attachments
import com.neveloopp.mochat.ui.theme.Ink

@Composable
fun rememberPicture(base64: String?): Bitmap? = remember(base64) { base64?.let(Attachments::decode) }

@Composable
fun Avatar(name: String, color: Int, picture: String?, size: Dp, modifier: Modifier = Modifier, online: Boolean = false) {
    val bitmap = rememberPicture(picture)
    val tint = Ink.tint(color)
    Box(modifier.size(size)) {
        Box(
            Modifier.fillMaxSize().clip(CircleShape).background(Brush.linearGradient(listOf(tint, lerp(tint, Color.Black, 0.55f)))),
            contentAlignment = Alignment.Center,
        ) {
            if (bitmap != null) {
                Image(bitmap.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
            } else {
                Text(
                    name.trim().split(' ').filter { it.isNotEmpty() }.take(2).joinToString("") { it.take(1).uppercase() },
                    color = Ink.White,
                    fontSize = (size.value * 0.36f).sp,
                    style = MaterialTheme.typography.titleMedium,
                )
            }
        }
        if (online) {
            Box(
                Modifier.align(Alignment.BottomEnd).size(size * 0.27f).clip(CircleShape)
                    .background(Ink.Black).padding(2.dp).clip(CircleShape).background(Ink.Online),
            )
        }
    }
}

@Composable
fun CircleButton(icon: ImageVector, label: String, modifier: Modifier = Modifier, filled: Boolean = false, size: Dp = 42.dp, onClick: () -> Unit) {
    Box(
        modifier.size(size).press3D(pressedScale = 0.9f).clip(CircleShape)
            .background(if (filled) Ink.Primary else Color.White.copy(alpha = 0.1f))
            .tap(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, label, tint = if (filled) Ink.Black else Ink.White, modifier = Modifier.size(size * 0.5f))
    }
}

@Composable
fun BackButton(onBack: () -> Unit) = CircleButton(Icons.AutoMirrored.Rounded.ArrowBack, "Volver", onClick = onBack)

@Composable
fun PillButton(text: String, modifier: Modifier = Modifier, primary: Boolean = true, enabled: Boolean = true, danger: Boolean = false, onClick: () -> Unit) {
    val background = when {
        danger -> Ink.Danger.copy(alpha = 0.16f)
        primary -> Ink.Primary
        else -> Color.White.copy(alpha = 0.1f)
    }
    val content = when {
        danger -> Ink.Danger
        primary -> Ink.Black
        else -> Ink.White
    }
    Box(
        modifier.height(50.dp).press3D().clip(CircleShape)
            .background(background.copy(alpha = background.alpha * if (enabled) 1f else 0.4f))
            .tap { if (enabled) onClick() }
            .padding(horizontal = 22.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(text, color = content, style = MaterialTheme.typography.titleMedium)
    }
}

@Composable
fun Field(
    value: String,
    onChange: (String) -> Unit,
    hint: String,
    modifier: Modifier = Modifier,
    secret: Boolean = false,
    singleLine: Boolean = true,
    keyboard: KeyboardType = KeyboardType.Text,
    leading: ImageVector? = null,
) {
    Row(
        modifier.fillMaxWidth().clip(RoundedCornerShape(if (singleLine) 26.dp else 20.dp)).background(Ink.Field)
            .padding(horizontal = 18.dp, vertical = 15.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        leading?.let {
            Icon(it, null, tint = Ink.Soft, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(10.dp))
        }
        Box(Modifier.weight(1f)) {
            if (value.isEmpty()) Text(hint, color = Ink.Soft, style = MaterialTheme.typography.bodyLarge)
            BasicTextField(
                value = value,
                onValueChange = onChange,
                singleLine = singleLine,
                maxLines = if (singleLine) 1 else 5,
                textStyle = MaterialTheme.typography.bodyLarge.copy(color = Ink.White),
                cursorBrush = SolidColor(Ink.White),
                visualTransformation = if (secret) PasswordVisualTransformation() else VisualTransformation.None,
                keyboardOptions = KeyboardOptions(
                    keyboardType = if (secret) KeyboardType.Password else keyboard,
                    imeAction = if (singleLine) ImeAction.Done else ImeAction.Default,
                ),
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

@Composable
fun Chips(options: List<String>, selected: Int, onPick: (Int) -> Unit, modifier: Modifier = Modifier) {
    Row(modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        options.forEachIndexed { index, label ->
            val color by animateColorAsState(if (index == selected) Ink.Primary else Ink.Field, label = "chip")
            val text by animateColorAsState(if (index == selected) Ink.Black else Ink.White, label = "chipText")
            Box(
                Modifier.press3D().clip(CircleShape).background(color).tap { onPick(index) }.padding(horizontal = 16.dp, vertical = 9.dp),
            ) {
                Text(label, color = text, style = MaterialTheme.typography.labelLarge)
            }
        }
    }
}

@Composable
fun AppSwitch(checked: Boolean, onChange: (Boolean) -> Unit) {
    val progress by animateFloatAsState(if (checked) 1f else 0f, tween(150), label = "switch")
    Box(
        Modifier.size(52.dp, 32.dp).tap { onChange(!checked) }.drawBehind {
            val corner = CornerRadius(size.height / 2f)
            drawRoundRect(Ink.Soft.copy(alpha = progress), cornerRadius = corner)
            drawRoundRect(Ink.Soft.copy(alpha = 0.45f), cornerRadius = corner, style = Stroke(1.dp.toPx()))
            val radius = 12.dp.toPx()
            val x = 4.dp.toPx() + radius + (size.width - 8.dp.toPx() - radius * 2f) * progress
            drawCircle(lerp(Ink.Soft, Ink.White, progress), radius, Offset(x, size.height / 2f))
        },
    )
}

@Composable
fun Group(modifier: Modifier = Modifier, title: String? = null, content: @Composable ColumnScope.() -> Unit) {
    Column(modifier.fillMaxWidth()) {
        title?.let {
            Text(it, color = Ink.Primary, style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(start = 6.dp, bottom = 8.dp, top = 14.dp))
        }
        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(28.dp)).background(Ink.Field).padding(vertical = 6.dp), content = content)
    }
}

@Composable
fun Entry(
    title: String,
    modifier: Modifier = Modifier,
    detail: String? = null,
    icon: ImageVector? = null,
    danger: Boolean = false,
    leading: (@Composable () -> Unit)? = null,
    trailing: (@Composable () -> Unit)? = null,
    onClick: (() -> Unit)? = null,
) {
    Row(
        modifier.fillMaxWidth().then(if (onClick != null) Modifier.tap(onClick = onClick) else Modifier)
            .padding(horizontal = 18.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (leading != null) {
            leading()
            Spacer(Modifier.width(14.dp))
        } else if (icon != null) {
            Box(Modifier.size(34.dp).clip(CircleShape).background(if (danger) Ink.Danger else Color(0xFFE5E5EA)), contentAlignment = Alignment.Center) {
                Icon(icon, null, tint = Color(0xFF1C1C1E), modifier = Modifier.size(18.dp))
            }
            Spacer(Modifier.width(14.dp))
        }
        Column(Modifier.weight(1f)) {
            Text(title, color = if (danger) Ink.Danger else Ink.White, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            detail?.let { Text(it, color = Ink.Soft, style = MaterialTheme.typography.labelMedium) }
        }
        trailing?.let {
            Spacer(Modifier.width(10.dp))
            it()
        }
    }
}

@Composable
fun Sheet(onDismiss: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = Ink.Sheet,
        shape = RoundedCornerShape(topStart = 32.dp, topEnd = 32.dp),
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        dragHandle = {
            Box(Modifier.padding(vertical = 12.dp).size(120.dp, 5.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.3f)))
        },
    ) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(bottom = 18.dp).imePadding(), content = content)
    }
}

@Composable
fun Glow(left: Color, right: Color, modifier: Modifier = Modifier) {}
