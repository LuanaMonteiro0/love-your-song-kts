package com.loveyoursong.app.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.loveyoursong.app.ToastKind
import com.loveyoursong.app.ToastMessage
import com.loveyoursong.app.core.Track
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/** Capa quadrada da faixa (embutida → pasta → gerada), carregada fora da thread principal. */
@Composable
fun CoverImage(track: Track?, modifier: Modifier = Modifier, corner: Dp = 12.dp, px: Int = 320) {
    val controller = LocalAppController.current
    val folderCover = track?.let { controller.covers.folderCovers[it.folder] }
    val bitmap by produceState<ImageBitmap?>(
        initialValue = track?.let { controller.covers.peek(it, px)?.asImageBitmap() },
        key1 = listOf(track?.path, track?.mtime, track?.size, folderCover, px),
    ) {
        if (track == null) {
            value = null
            return@produceState
        }
        value = controller.covers.peek(track, px)?.asImageBitmap()
            ?: withContext(Dispatchers.IO) { controller.covers.cover(track, px).asImageBitmap() }
    }
    Box(modifier.clip(RoundedCornerShape(corner)).background(C.SurfaceSoft), contentAlignment = Alignment.Center) {
        val bmp = bitmap
        if (bmp != null) {
            Image(
                bitmap = bmp,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.matchParentSize(),
            )
        } else {
            Icon(
                AppIcons.music,
                contentDescription = null,
                tint = C.Faint,
                modifier = Modifier.fillMaxSize(0.36f),
            )
        }
    }
}

@Composable
fun IconBtn(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    tint: Color = C.TextSoft,
    size: Dp = 40.dp,
    iconSize: Dp = 20.dp,
    enabled: Boolean = true,
    background: Color? = null,
    borderColor: Color? = null,
) {
    var m = modifier.size(size).clip(CircleShape)
    if (background != null) m = m.background(background)
    if (borderColor != null) m = m.border(1.dp, borderColor, CircleShape)
    Box(
        modifier = m.clickable(enabled = enabled, role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = if (enabled) tint else tint.copy(alpha = 0.35f),
            modifier = Modifier.size(iconSize),
        )
    }
}

@Composable
fun Pill(
    text: String,
    modifier: Modifier = Modifier,
    color: Color = C.TextSoft,
    background: Color = C.SurfaceHover,
    leading: ImageVector? = null,
    iconSize: Dp = 12.dp,
) {
    Row(
        modifier = modifier.clip(RoundedCornerShape(50)).background(background).padding(horizontal = 9.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (leading != null) {
            Icon(leading, contentDescription = null, tint = color, modifier = Modifier.size(iconSize))
            Spacer(Modifier.width(4.dp))
        }
        Text(text, color = color, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
    }
}

@Composable
fun AppButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    primary: Boolean = true,
    icon: ImageVector? = null,
    enabled: Boolean = true,
    danger: Boolean = false,
    compact: Boolean = false,
) {
    val bg = when {
        !enabled -> C.SurfaceHover.copy(alpha = 0.55f)
        primary && danger -> C.Danger
        primary -> C.Accent
        else -> C.SurfaceHover
    }
    val fg = when {
        !enabled -> C.Faint
        primary -> C.AccentInk
        danger -> C.Danger
        else -> C.TextSoft
    }
    val shape = RoundedCornerShape(12.dp)
    var base = modifier.clip(shape).background(bg)
    if (!primary && enabled) base = base.border(1.dp, C.Border, shape)
    base = base
        .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
        .padding(
            horizontal = if (compact) 12.dp else 16.dp,
            vertical = if (compact) 8.dp else 10.dp,
        )
    Row(base, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center) {
        if (icon != null) {
            Icon(icon, contentDescription = null, tint = fg, modifier = Modifier.size(if (compact) 16.dp else 18.dp))
            Spacer(Modifier.width(7.dp))
        }
        Text(
            text = text,
            color = fg,
            fontWeight = FontWeight.SemiBold,
            fontSize = if (compact) 13.sp else 14.sp,
            maxLines = 1,
        )
    }
}

@Composable
fun FilterChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    count: Int? = null,
    icon: ImageVector? = null,
) {
    val shape = RoundedCornerShape(50)
    val bg = if (selected) C.Accent else C.SurfaceSoft
    val fg = if (selected) C.AccentInk else C.TextSoft
    var m = modifier.clip(shape).background(bg)
    if (!selected) m = m.border(1.dp, C.Border, shape)
    Row(
        modifier = m.clickable(role = Role.Tab, onClick = onClick).padding(horizontal = 13.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) {
            Icon(icon, contentDescription = null, tint = fg, modifier = Modifier.size(14.dp))
            Spacer(Modifier.width(5.dp))
        }
        Text(
            label,
            color = fg,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
            fontSize = 13.sp,
            maxLines = 1,
        )
        if (count != null) {
            Spacer(Modifier.width(6.dp))
            Text(
                count.toString(),
                color = if (selected) C.AccentInk.copy(alpha = 0.68f) else C.Muted,
                fontSize = 11.5.sp,
                fontWeight = FontWeight.SemiBold,
            )
        }
    }
}

/**
 * Alterna o modo handsfree: mantém a tela acesa enquanto o app está em primeiro plano
 * (funciona com ou sem música e em qualquer tela). Compacto = só ícone; largo = pílula.
 */
@Composable
fun HandsfreeToggle(
    compact: Boolean,
    modifier: Modifier = Modifier,
    buttonSize: Dp = 38.dp,
    iconSize: Dp = 18.dp,
) {
    val controller = LocalAppController.current
    val enabled by controller.handsFree.collectAsStateWithLifecycle()
    val description = if (enabled) {
        "Desativar modo handsfree (tela sempre ativa)"
    } else {
        "Ativar modo handsfree (tela sempre ativa)"
    }
    if (compact) {
        IconBtn(
            icon = AppIcons.sun,
            contentDescription = description,
            onClick = { controller.toggleHandsFree() },
            modifier = modifier,
            tint = if (enabled) C.AccentInk else C.Muted,
            size = buttonSize,
            iconSize = iconSize,
            background = if (enabled) C.Accent else null,
            borderColor = if (enabled) null else C.Border,
        )
    } else {
        FilterChip(
            label = "Handsfree",
            selected = enabled,
            onClick = { controller.toggleHandsFree() },
            modifier = modifier,
            icon = AppIcons.sun,
        )
    }
}

/** Botão do timer para dormir: compacto = ícone de relógio; largo = pílula. Fica aceso quando ativo. */
@Composable
fun SleepTimerButton(
    compact: Boolean,
    modifier: Modifier = Modifier,
    buttonSize: Dp = 38.dp,
    iconSize: Dp = 18.dp,
) {
    val controller = LocalAppController.current
    val actions = LocalActions.current
    val endsAt by controller.sleepTimerEndsAt.collectAsStateWithLifecycle()
    val atTrackEnd by controller.sleepTimerAtTrackEnd.collectAsStateWithLifecycle()
    val active = endsAt != null || atTrackEnd
    if (compact) {
        IconBtn(
            icon = AppIcons.clock,
            contentDescription = if (active) "Timer para dormir ativo" else "Timer para dormir",
            onClick = { actions.showDialog(AppDialog.SleepTimer) },
            modifier = modifier,
            tint = if (active) C.AccentInk else C.Muted,
            size = buttonSize,
            iconSize = iconSize,
            background = if (active) C.Accent else null,
            borderColor = if (active) null else C.Border,
        )
    } else {
        FilterChip(
            label = if (active) "Timer ativo" else "Timer",
            selected = active,
            onClick = { actions.showDialog(AppDialog.SleepTimer) },
            modifier = modifier,
            icon = AppIcons.clock,
        )
    }
}

@Composable
fun ViewToggle(albumsSelected: Boolean, onTracks: () -> Unit, onAlbums: () -> Unit, modifier: Modifier = Modifier) {
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .background(C.SurfaceSoft)
            .border(1.dp, C.Border, RoundedCornerShape(12.dp))
            .padding(3.dp),
    ) {
        ToggleCell(AppIcons.list, "Faixas", selected = !albumsSelected, onClick = onTracks)
        ToggleCell(AppIcons.grid, "Álbuns", selected = albumsSelected, onClick = onAlbums)
    }
}

@Composable
private fun ToggleCell(icon: ImageVector, label: String, selected: Boolean, onClick: () -> Unit) {
    val fg = if (selected) C.AccentInk else C.Muted
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(9.dp))
            .background(if (selected) C.Accent else Color.Transparent)
            .clickable(role = Role.Tab, onClick = onClick)
            .padding(horizontal = 11.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, contentDescription = null, tint = fg, modifier = Modifier.size(15.dp))
        Spacer(Modifier.width(5.dp))
        Text(label, color = fg, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
    }
}

@Composable
fun AppTextField(
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    placeholder: String = "",
    leadingIcon: ImageVector? = null,
    trailing: (@Composable () -> Unit)? = null,
    onDone: (() -> Unit)? = null,
    singleLine: Boolean = true,
) {
    val shape = RoundedCornerShape(12.dp)
    BasicTextField(
        value = value,
        onValueChange = onValueChange,
        singleLine = singleLine,
        textStyle = TextStyle(color = C.Text, fontSize = 15.sp),
        cursorBrush = SolidColor(C.Accent),
        keyboardOptions = KeyboardOptions(imeAction = if (onDone != null) ImeAction.Done else ImeAction.Search),
        keyboardActions = KeyboardActions(onDone = { onDone?.invoke() }, onSearch = { onDone?.invoke() }),
        modifier = modifier
            .height(46.dp)
            .clip(shape)
            .background(C.Field)
            .border(1.dp, C.Border, shape),
        decorationBox = { inner ->
            Row(
                modifier = Modifier.fillMaxSize().padding(horizontal = 13.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (leadingIcon != null) {
                    Icon(leadingIcon, contentDescription = null, tint = C.Muted, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(9.dp))
                }
                Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                    if (value.isEmpty() && placeholder.isNotEmpty()) {
                        Text(placeholder, color = C.Faint, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    inner()
                }
                if (trailing != null) trailing()
            }
        },
    )
}

@Composable
fun ActionRow(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    tint: Color = C.Text,
    iconTint: Color? = null,
    enabled: Boolean = true,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, contentDescription = null, tint = if (enabled) (iconTint ?: tint) else C.Faint, modifier = Modifier.size(19.dp))
        Spacer(Modifier.width(12.dp))
        Text(
            label,
            color = if (enabled) tint else C.Faint,
            fontSize = 14.5.sp,
            fontWeight = FontWeight.Medium,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
fun EmptyState(
    icon: ImageVector,
    title: String,
    message: String,
    modifier: Modifier = Modifier,
    actionText: String? = null,
    actionIcon: ImageVector? = null,
    onAction: (() -> Unit)? = null,
    secondaryText: String? = null,
    onSecondary: (() -> Unit)? = null,
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 24.dp, vertical = 36.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            modifier = Modifier
                .size(76.dp)
                .clip(CircleShape)
                .background(C.SurfaceSoft)
                .border(1.dp, C.Border, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Icon(icon, contentDescription = null, tint = C.Accent, modifier = Modifier.size(32.dp))
        }
        Spacer(Modifier.height(18.dp))
        Text(title, style = MaterialTheme.typography.headlineSmall, textAlign = TextAlign.Center)
        Spacer(Modifier.height(8.dp))
        Text(
            message,
            style = MaterialTheme.typography.bodyMedium,
            color = C.Muted,
            textAlign = TextAlign.Center,
            modifier = Modifier.widthIn(max = 420.dp),
        )
        if (actionText != null && onAction != null) {
            Spacer(Modifier.height(20.dp))
            AppButton(actionText, onAction, icon = actionIcon)
        }
        if (secondaryText != null && onSecondary != null) {
            Spacer(Modifier.height(10.dp))
            AppButton(secondaryText, onSecondary, primary = false)
        }
    }
}

// -- Diálogos ----------------------------------------------------------------

@Composable
fun AppDialog(title: String, onDismiss: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = onDismiss,
                )
                .padding(20.dp),
            contentAlignment = Alignment.Center,
        ) {
            Column(
                modifier = Modifier
                    .widthIn(max = 460.dp)
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(20.dp))
                    .background(C.Surface)
                    .border(1.dp, C.Border, RoundedCornerShape(20.dp))
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = {},
                    )
                    .padding(20.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(title, style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
                    IconBtn(AppIcons.x, "Fechar", onDismiss, size = 34.dp, iconSize = 18.dp, tint = C.Muted)
                }
                Spacer(Modifier.height(12.dp))
                content()
            }
        }
    }
}

@Composable
fun ConfirmDialog(
    title: String,
    message: String,
    confirmText: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    danger: Boolean = false,
) {
    AppDialog(title, onDismiss) {
        Text(message, style = MaterialTheme.typography.bodyMedium, color = C.TextSoft)
        Spacer(Modifier.height(20.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.End)) {
            AppButton("Cancelar", onDismiss, primary = false)
            AppButton(confirmText, {
                onConfirm()
                onDismiss()
            }, danger = danger)
        }
    }
}

@Composable
fun NameDialog(
    title: String,
    initial: String,
    confirmText: String,
    placeholder: String,
    hint: String? = null,
    onConfirm: (String) -> Unit,
    onDismiss: () -> Unit,
    validate: (String) -> String?,
) {
    var text by remember { mutableStateOf(initial) }
    var error by remember { mutableStateOf<String?>(null) }
    val focus = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    val submit: () -> Unit = {
        val problem = validate(text)
        if (problem != null) {
            error = problem
        } else {
            onConfirm(text)
            onDismiss()
        }
    }
    AppDialog(title, onDismiss) {
        AppTextField(
            value = text,
            onValueChange = {
                text = it
                if (error != null) error = null
            },
            placeholder = placeholder,
            modifier = Modifier.fillMaxWidth().focusRequester(focus),
            onDone = submit,
        )
        if (hint != null && error == null) {
            Spacer(Modifier.height(6.dp))
            Text(hint, color = C.Muted, fontSize = 12.sp)
        }
        if (error != null) {
            Spacer(Modifier.height(6.dp))
            Text(error!!, color = C.Danger, fontSize = 12.5.sp)
        }
        Spacer(Modifier.height(18.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.End)) {
            AppButton("Cancelar", onDismiss, primary = false)
            AppButton(confirmText, submit)
        }
    }
    LaunchedEffect(Unit) {
        delay(80)
        runCatching { focus.requestFocus() }
        runCatching { keyboard?.show() }
    }
}

// -- Avisos (toasts) ---------------------------------------------------------

@Composable
fun ToastHost(bottomPadding: Dp = 150.dp) {
    val controller = LocalAppController.current
    val toasts = remember { mutableStateListOf<ToastMessage>() }
    LaunchedEffect(controller) {
        controller.toasts.collect { message ->
            if (toasts.size >= 3) toasts.removeAt(0)
            toasts.add(message)
        }
    }
    Box(
        modifier = Modifier.fillMaxSize().padding(bottom = bottomPadding, start = 16.dp, end = 16.dp),
        contentAlignment = Alignment.BottomCenter,
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            toasts.forEach { message ->
                androidx.compose.runtime.key(message.id) {
                    ToastCard(message) { toasts.removeAll { it.id == message.id } }
                }
            }
        }
    }
}

@Composable
private fun ToastCard(message: ToastMessage, onTimeout: () -> Unit) {
    LaunchedEffect(message.id) {
        delay(3400)
        onTimeout()
    }
    val iconTint = when (message.kind) {
        ToastKind.INFO -> C.Info
        ToastKind.SUCCESS -> C.Mint
        ToastKind.ERROR -> C.Danger
    }
    val outline = when (message.kind) {
        ToastKind.INFO -> C.BorderStrong
        ToastKind.SUCCESS -> C.Mint.copy(alpha = 0.55f)
        ToastKind.ERROR -> C.Danger.copy(alpha = 0.6f)
    }
    val icon = when (message.kind) {
        ToastKind.SUCCESS -> AppIcons.check
        else -> AppIcons.alert
    }
    Row(
        modifier = Modifier
            .widthIn(max = 460.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(C.SurfaceHover)
            .border(1.dp, outline, RoundedCornerShape(14.dp))
            .padding(horizontal = 14.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, contentDescription = null, tint = iconTint, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(10.dp))
        Text(message.text, color = C.Text, fontSize = 13.5.sp, lineHeight = 18.sp, modifier = Modifier.weight(1f, fill = false))
    }
}
