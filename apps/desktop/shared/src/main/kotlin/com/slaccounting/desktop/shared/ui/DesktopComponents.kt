package com.slaccounting.desktop.shared.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.painter.BitmapPainter
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.jetbrains.skia.Image as SkiaImage
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

val PrussianBlue = Color(0xFF0B2540)
val PrussianLight = Color(0xFF153B61)
val CeruleanBlue = Color(0xFF1E6B9E)
val SkyAccent = Color(0xFF38BDF8)
val AliceBlue = Color(0xFFF0F4F8)
val SurfaceBg = Color(0xFFF4F7FB)
val CardBorder = Color(0xFFE2E8F0)
val TextMuted = Color(0xFF64748B)
val JasmineGold = Color(0xFFFACC15)
val EmeraldSuccess = Color(0xFF10B981)
val AmberWarn = Color(0xFFF59E0B)
val RoseError = Color(0xFFEF4444)

private val DesktopColorScheme = lightColorScheme(
    primary = PrussianBlue,
    onPrimary = Color.White,
    secondary = CeruleanBlue,
    onSecondary = Color.White,
    tertiary = JasmineGold,
    background = SurfaceBg,
    onBackground = Color(0xFF0F172A),
    surface = Color.White,
    onSurface = Color(0xFF0F172A),
    surfaceVariant = AliceBlue,
    outline = CardBorder
)

@Composable
fun DesktopTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = DesktopColorScheme,
        content = content
    )
}

private val imageCache = ConcurrentHashMap<String, ImageBitmap>()
private val imageClient = OkHttpClient.Builder()
    .connectTimeout(10, TimeUnit.SECONDS)
    .readTimeout(15, TimeUnit.SECONDS)
    .build()

fun resolveMediaUrl(raw: String?, rootBaseUrl: String): String? {
    val clean = raw?.trim().orEmpty()
    if (clean.isBlank()) return null
    if (clean.startsWith("http://") || clean.startsWith("https://")) return clean
    return "${rootBaseUrl.trimEnd('/')}/${clean.trimStart('/')}"
}

fun extractYoutubeId(url: String?): String? {
    val raw = url?.trim().orEmpty()
    if (raw.isBlank()) return null
    if (Regex("^[a-zA-Z0-9_-]{11}$").matches(raw)) return raw
    val regex = Regex("(?:youtube\\.com/(?:watch\\?.*v=|v/|embed/|shorts/|live/)|youtu\\.be/)([\\w-]{11})")
    return regex.find(raw)?.groupValues?.getOrNull(1)
}

@Composable
fun DesktopNetworkImage(
    url: String?,
    rootBaseUrl: String,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    fallbackIcon: ImageVector = Icons.Default.Image
) {
    val fullUrl = remember(url, rootBaseUrl) { resolveMediaUrl(url, rootBaseUrl) }
    var bitmap by remember(fullUrl) { mutableStateOf(fullUrl?.let { imageCache[it] }) }

    LaunchedEffect(fullUrl) {
        if (fullUrl != null && bitmap == null) {
            bitmap = withContext(Dispatchers.IO) {
                runCatching {
                    val req = Request.Builder().url(fullUrl).get().build()
                    imageClient.newCall(req).execute().use { res ->
                        if (!res.isSuccessful) return@use null
                        val bytes = res.body?.bytes() ?: return@use null
                        val img = SkiaImage.makeFromEncoded(bytes).toComposeImageBitmap()
                        if (imageCache.size > 150) imageCache.clear()
                        imageCache[fullUrl] = img
                        img
                    }
                }.getOrNull()
            }
        }
    }

    Box(
        modifier = modifier.background(
            Brush.linearGradient(listOf(PrussianBlue, CeruleanBlue))
        ),
        contentAlignment = Alignment.Center
    ) {
        val loaded = bitmap
        if (loaded != null) {
            Image(
                bitmap = loaded,
                contentDescription = contentDescription,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        } else {
            Icon(
                fallbackIcon,
                contentDescription = contentDescription,
                tint = Color.White.copy(alpha = 0.65f),
                modifier = Modifier.size(32.dp)
            )
        }
    }
}

@Composable
fun DesktopHeroBanner(
    badge: String,
    title: String,
    subtitle: String,
    modifier: Modifier = Modifier,
    trailing: (@Composable () -> Unit)? = null
) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .background(
                Brush.linearGradient(
                    colors = listOf(PrussianBlue, PrussianLight, CeruleanBlue)
                )
            )
            .padding(22.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Surface(
                    color = JasmineGold.copy(alpha = 0.18f),
                    shape = RoundedCornerShape(50),
                    border = BorderStroke(1.dp, JasmineGold.copy(alpha = 0.4f))
                ) {
                    Text(
                        badge.uppercase(),
                        color = JasmineGold,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                    )
                }
                Text(
                    title,
                    color = Color.White,
                    fontSize = 22.sp,
                    fontWeight = FontWeight.ExtraBold
                )
                Text(
                    subtitle,
                    color = Color.White.copy(alpha = 0.85f),
                    fontSize = 13.sp,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
            if (trailing != null) {
                Spacer(Modifier.width(16.dp))
                trailing()
            }
        }
    }
}

@Composable
fun DesktopModernCard(
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    val cardMod = if (onClick != null) modifier.clickable(onClick = onClick) else modifier
    Surface(
        modifier = cardMod,
        shape = RoundedCornerShape(18.dp),
        color = Color.White,
        border = BorderStroke(1.dp, CardBorder),
        shadowElevation = 2.dp
    ) {
        Column(modifier = Modifier.padding(16.dp), content = content)
    }
}

@Composable
fun DesktopStatusPill(
    text: String,
    bgColor: Color = CeruleanBlue.copy(alpha = 0.12f),
    textColor: Color = CeruleanBlue,
    icon: ImageVector? = null
) {
    Surface(
        color = bgColor,
        shape = RoundedCornerShape(50)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            if (icon != null) {
                Icon(icon, contentDescription = null, tint = textColor, modifier = Modifier.size(13.dp))
            }
            Text(
                text,
                color = textColor,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1
            )
        }
    }
}

@Composable
fun DesktopStatCard(
    title: String,
    value: String,
    subtitle: String,
    icon: ImageVector,
    accentColor: Color = CeruleanBlue,
    modifier: Modifier = Modifier
) {
    DesktopModernCard(modifier = modifier) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.Top
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(title, fontSize = 12.sp, color = TextMuted, fontWeight = FontWeight.SemiBold)
                Text(value, fontSize = 24.sp, fontWeight = FontWeight.ExtraBold, color = PrussianBlue)
                Text(subtitle, fontSize = 11.sp, color = accentColor, fontWeight = FontWeight.Medium)
            }
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(accentColor.copy(alpha = 0.12f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(icon, contentDescription = null, tint = accentColor, modifier = Modifier.size(22.dp))
            }
        }
    }
}

@Composable
fun DesktopSearchBar(
    query: String,
    onQueryChange: (String) -> Unit,
    placeholder: String = "Search...",
    modifier: Modifier = Modifier
) {
    OutlinedTextField(
        value = query,
        onValueChange = onQueryChange,
        placeholder = { Text(placeholder, color = TextMuted, fontSize = 13.sp) },
        leadingIcon = { Icon(Icons.Default.Search, contentDescription = null, tint = TextMuted) },
        trailingIcon = {
            if (query.isNotEmpty()) {
                IconButton(onClick = { onQueryChange("") }) {
                    Icon(Icons.Default.Close, contentDescription = "Clear", tint = TextMuted)
                }
            }
        },
        singleLine = true,
        shape = RoundedCornerShape(14.dp),
        colors = OutlinedTextFieldDefaults.colors(
            focusedBorderColor = CeruleanBlue,
            unfocusedBorderColor = CardBorder,
            focusedContainerColor = Color.White,
            unfocusedContainerColor = Color.White
        ),
        modifier = modifier
    )
}

@Composable
fun DesktopFilterRow(
    options: List<String>,
    selected: String,
    onSelect: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier.horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        options.forEach { option ->
            val isSelected = selected == option
            FilterChip(
                selected = isSelected,
                onClick = { onSelect(option) },
                label = { Text(option, fontSize = 12.sp, fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium) },
                shape = RoundedCornerShape(50),
                colors = FilterChipDefaults.filterChipColors(
                    selectedContainerColor = PrussianBlue,
                    selectedLabelColor = Color.White,
                    containerColor = Color.White,
                    labelColor = PrussianBlue
                )
            )
        }
    }
}

@Composable
fun DesktopFeedbackBanner(
    message: String,
    isError: Boolean = false,
    onDismiss: (() -> Unit)? = null
) {
    val bg = if (isError) RoseError.copy(alpha = 0.1f) else EmeraldSuccess.copy(alpha = 0.12f)
    val fg = if (isError) RoseError else Color(0xFF065F46)
    val icon = if (isError) Icons.Default.ErrorOutline else Icons.Default.CheckCircle

    Surface(
        color = bg,
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(1.dp, fg.copy(alpha = 0.28f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Icon(icon, contentDescription = null, tint = fg, modifier = Modifier.size(18.dp))
            Text(message, color = fg, fontSize = 13.sp, fontWeight = FontWeight.Medium, modifier = Modifier.weight(1f))
            if (onDismiss != null) {
                IconButton(onClick = onDismiss, modifier = Modifier.size(24.dp)) {
                    Icon(Icons.Default.Close, contentDescription = "Dismiss", tint = fg, modifier = Modifier.size(16.dp))
                }
            }
        }
    }
}

@Composable
fun DesktopEmptyState(
    icon: ImageVector,
    title: String,
    subtitle: String,
    modifier: Modifier = Modifier
) {
    DesktopModernCard(modifier = modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(vertical = 28.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(56.dp)
                    .clip(CircleShape)
                    .background(AliceBlue),
                contentAlignment = Alignment.Center
            ) {
                Icon(icon, contentDescription = null, tint = CeruleanBlue, modifier = Modifier.size(28.dp))
            }
            Text(title, fontSize = 16.sp, fontWeight = FontWeight.Bold, color = PrussianBlue)
            Text(subtitle, fontSize = 13.sp, color = TextMuted)
        }
    }
}

@Composable
fun rememberAppWindowIcon(): Painter? {
    return remember {
        runCatching {
            val stream = Thread.currentThread().contextClassLoader.getResourceAsStream("app-icon.png") ?: return@runCatching null
            val bytes = stream.use { it.readBytes() }
            BitmapPainter(SkiaImage.makeFromEncoded(bytes).toComposeImageBitmap())
        }.getOrNull()
    }
}

