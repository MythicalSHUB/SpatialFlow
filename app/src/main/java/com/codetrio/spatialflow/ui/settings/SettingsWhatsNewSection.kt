@file:OptIn(
    ExperimentalMaterial3Api::class,
    ExperimentalMaterial3ExpressiveApi::class
)

package com.codetrio.spatialflow.ui.settings

import com.codetrio.spatialflow.ui.components.ExpressiveButtonTokens
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LargeTopAppBar
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.navigation.NavController
import com.codetrio.spatialflow.ui.explore.ImageSemanticSize
import com.codetrio.spatialflow.ui.explore.SpatialImage
import com.codetrio.spatialflow.update.GitHubReleaseClient
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private val MARKDOWN_IMAGE_REGEX = Regex("!\\s*\\[.*?]\\s*\\((.*?)\\)")
private val HTML_IMG_REGEX = Regex("<img.*?src=[\"'](.*?)[\"'].*?>", RegexOption.IGNORE_CASE)
private val IMAGE_EXT_REGEX = Regex("\\.(gif|png|jpe?g|webp)", RegexOption.IGNORE_CASE)
private val BOLD_ASTERISK_REGEX = Regex("\\*\\*(.*?)\\*\\*")
private val BOLD_UNDERSCORE_REGEX = Regex("__(.*?)__")
private val HEADER_HASH_REGEX = Regex("^#+\\s*")

internal sealed interface ChangelogLine {
    data class Image(val url: String) : ChangelogLine
    data class Header(val text: String) : ChangelogLine
    data class Callout(val text: String) : ChangelogLine
    data class Bullet(val text: String) : ChangelogLine
    data object Divider : ChangelogLine
    data class Paragraph(val text: String) : ChangelogLine
}

internal fun parseChangelogLines(raw: String): List<ChangelogLine> {
    if (raw.isBlank()) return emptyList()
    val rawLines = raw.split("\n")
    val parsed = ArrayList<ChangelogLine>(rawLines.size)
    for (line in rawLines) {
        val trimmed = line.trim()
        if (trimmed.isEmpty()) continue

        val imgUrl = when {
            trimmed.startsWith("![") -> {
                MARKDOWN_IMAGE_REGEX.find(trimmed)?.groupValues?.getOrNull(1)
            }
            trimmed.startsWith("<img", ignoreCase = true) -> {
                HTML_IMG_REGEX.find(trimmed)?.groupValues?.getOrNull(1)
            }
            trimmed.startsWith("http") && IMAGE_EXT_REGEX.containsMatchIn(trimmed) -> {
                trimmed
            }
            else -> null
        }

        if (imgUrl != null) {
            parsed.add(ChangelogLine.Image(imgUrl.trim()))
            continue
        }

        val cleanLine = trimmed
            .replace(BOLD_ASTERISK_REGEX, "$1")
            .replace(BOLD_UNDERSCORE_REGEX, "$1")

        when {
            cleanLine.startsWith("#") -> {
                parsed.add(ChangelogLine.Header(cleanLine.replace(HEADER_HASH_REGEX, "")))
            }
            cleanLine.startsWith("Important:", ignoreCase = true) ||
                cleanLine.startsWith("Note:", ignoreCase = true) ||
                cleanLine.startsWith("Warning:", ignoreCase = true) -> {
                parsed.add(ChangelogLine.Callout(cleanLine))
            }
            cleanLine == "---" -> {
                parsed.add(ChangelogLine.Divider)
            }
            cleanLine.startsWith("•") || cleanLine.startsWith("-") || cleanLine.startsWith("*") -> {
                val cleanBullet = cleanLine
                    .removePrefix("•")
                    .removePrefix("-")
                    .removePrefix("*")
                    .trim()
                parsed.add(ChangelogLine.Bullet(cleanBullet))
            }
            else -> {
                parsed.add(ChangelogLine.Paragraph(cleanLine))
            }
        }
    }
    return parsed
}

private data class ParsedReleaseItem(
    val tagName: String,
    val lines: List<ChangelogLine>
)

private data class ParsedReleaseGroup(
    val majorVersion: String,
    val releases: List<ParsedReleaseItem>
)

@Composable
fun WhatsNewScreen(navController: NavController) {
    val releaseGroups by produceState<List<ParsedReleaseGroup>?>(initialValue = null) {
        value = withContext(Dispatchers.IO) {
            val client = GitHubReleaseClient("MythicalSHUB", "SpatialFlow")
            val fetched = client.getAllReleases()
            withContext(Dispatchers.Default) {
                fetched.groupBy { release ->
                    release.tagName.removePrefix("v").removePrefix("V").substringBefore('.')
                }.map { (majorVersion, majorReleases) ->
                    ParsedReleaseGroup(
                        majorVersion = majorVersion,
                        releases = majorReleases.map { release ->
                            ParsedReleaseItem(
                                tagName = release.tagName,
                                lines = parseChangelogLines(release.changelog ?: "")
                            )
                        }
                    )
                }
            }
        }
    }

    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()

    Scaffold(
        modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        topBar = {
            LargeTopAppBar(
                title = { Text("What's New") },
                navigationIcon = {
                    IconButton(onClick = { navController.popBackStack() }, shapes = ExpressiveButtonTokens.iconShapes()) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
                scrollBehavior = scrollBehavior,
                colors = TopAppBarDefaults.largeTopAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface,
                    scrolledContainerColor = MaterialTheme.colorScheme.surfaceContainer,
                    titleContentColor = MaterialTheme.colorScheme.primary
                )
            )
        }
    ) { paddingValues ->
        val groups = releaseGroups
        if (groups == null) {
            Box(modifier = Modifier.fillMaxSize().padding(paddingValues), contentAlignment = Alignment.Center) {
                LoadingIndicator(modifier = Modifier.size(48.dp))
            }
        } else if (groups.isEmpty()) {
            Box(modifier = Modifier.fillMaxSize().padding(paddingValues), contentAlignment = Alignment.Center) {
                Text("No releases found.", style = MaterialTheme.typography.bodyLarge)
            }
        } else {
            val colorScheme = MaterialTheme.colorScheme
            val colorRoles = remember(colorScheme) {
                listOf(
                    colorScheme.primaryContainer to colorScheme.onPrimaryContainer,
                    colorScheme.secondaryContainer to colorScheme.onSecondaryContainer,
                    colorScheme.tertiaryContainer to colorScheme.onTertiaryContainer,
                    colorScheme.errorContainer to colorScheme.onErrorContainer
                )
            }

            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(paddingValues)
                    .padding(horizontal = 24.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
                contentPadding = PaddingValues(top = 24.dp, bottom = 120.dp)
            ) {
                groups.forEach { group ->
                    val majorVersion = group.majorVersion
                    item(key = "header_$majorVersion", contentType = "version_header") {
                        Text(
                            text = "Version $majorVersion Series",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.primary,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(top = 16.dp, bottom = 8.dp)
                        )
                    }

                    itemsIndexed(
                        items = group.releases,
                        key = { _, rel -> "rel_${majorVersion}_${rel.tagName}" },
                        contentType = { _, _ -> "release_card" }
                    ) { index, release ->
                        val (containerColor, onContainerColor) = colorRoles[index % colorRoles.size]

                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap)
                        ) {
                            Surface(
                                modifier = Modifier.fillMaxWidth(),
                                shape = getSettingsSegmentedShape(index = 0, total = 2),
                                color = containerColor
                            ) {
                                ListItem(
                                    headlineContent = {
                                        Text(
                                            text = release.tagName,
                                            style = MaterialTheme.typography.titleLarge,
                                            color = onContainerColor,
                                            fontWeight = FontWeight.Bold
                                        )
                                    },
                                    colors = ListItemDefaults.colors(containerColor = Color.Transparent)
                                )
                            }

                            Surface(
                                modifier = Modifier.fillMaxWidth(),
                                shape = getSettingsSegmentedShape(index = 1, total = 2),
                                color = MaterialTheme.colorScheme.surfaceContainerHigh
                            ) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(16.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    val primaryColor = MaterialTheme.colorScheme.primary

                                    release.lines.forEach { parsedLine ->
                                        when (parsedLine) {
                                            is ChangelogLine.Image -> {
                                                SpatialImage(
                                                    model = parsedLine.url,
                                                    contentDescription = "Release Image",
                                                    size = ImageSemanticSize.Cover,
                                                    shape = RoundedCornerShape(12.dp),
                                                    contentScale = ContentScale.FillWidth,
                                                    modifier = Modifier
                                                        .fillMaxWidth()
                                                        .defaultMinSize(minHeight = 120.dp)
                                                        .background(MaterialTheme.colorScheme.surfaceContainerHighest)
                                                )
                                            }
                                            is ChangelogLine.Header -> {
                                                Text(
                                                    text = parsedLine.text,
                                                    style = MaterialTheme.typography.titleMedium,
                                                    fontWeight = FontWeight.Bold,
                                                    color = primaryColor,
                                                    modifier = Modifier.padding(top = 8.dp, bottom = 2.dp)
                                                )
                                            }
                                            is ChangelogLine.Callout -> {
                                                Box(
                                                    modifier = Modifier
                                                        .fillMaxWidth()
                                                        .padding(vertical = 4.dp)
                                                        .clip(RoundedCornerShape(4.dp))
                                                        .background(primaryColor.copy(alpha = 0.08f))
                                                        .drawBehind {
                                                            val barWidth = 4.dp.toPx()
                                                            val padStart = 12.dp.toPx()
                                                            val padVert = 8.dp.toPx()
                                                            val radius = 2.dp.toPx()
                                                            drawRoundRect(
                                                                color = primaryColor,
                                                                topLeft = Offset(padStart, padVert),
                                                                size = Size(
                                                                    width = barWidth,
                                                                    height = (size.height - padVert * 2f).coerceAtLeast(0f)
                                                                ),
                                                                cornerRadius = CornerRadius(radius, radius)
                                                            )
                                                        }
                                                        .padding(start = 28.dp, top = 8.dp, end = 12.dp, bottom = 8.dp)
                                                ) {
                                                    Text(
                                                        text = parsedLine.text,
                                                        style = MaterialTheme.typography.bodyMedium,
                                                        color = MaterialTheme.colorScheme.onSurface,
                                                        lineHeight = 20.sp
                                                    )
                                                }
                                            }
                                            is ChangelogLine.Bullet -> {
                                                Row(
                                                    modifier = Modifier.fillMaxWidth().padding(vertical = 1.dp),
                                                    verticalAlignment = Alignment.Top
                                                ) {
                                                    Text(
                                                        text = "•",
                                                        style = MaterialTheme.typography.bodyMedium,
                                                        color = primaryColor,
                                                        modifier = Modifier.padding(end = 8.dp)
                                                    )
                                                    Text(
                                                        text = parsedLine.text,
                                                        style = MaterialTheme.typography.bodyMedium,
                                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                        modifier = Modifier.weight(1f),
                                                        lineHeight = 20.sp
                                                    )
                                                }
                                            }
                                            ChangelogLine.Divider -> {
                                                Box(
                                                    modifier = Modifier
                                                        .fillMaxWidth()
                                                        .padding(vertical = 8.dp)
                                                        .height(1.dp)
                                                        .background(MaterialTheme.colorScheme.outlineVariant)
                                                )
                                            }
                                            is ChangelogLine.Paragraph -> {
                                                Text(
                                                    text = parsedLine.text,
                                                    style = MaterialTheme.typography.bodyMedium,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                    lineHeight = 20.sp
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
