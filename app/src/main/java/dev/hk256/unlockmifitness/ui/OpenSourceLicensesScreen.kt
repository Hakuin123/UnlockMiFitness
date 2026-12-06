package dev.hk256.unlockmifitness.ui

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.HorizontalDivider
import top.yukonga.miuix.kmp.basic.MiuixScrollBehavior
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.basic.SnackbarHost
import top.yukonga.miuix.kmp.basic.SnackbarHostState
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.basic.TopAppBar
import top.yukonga.miuix.kmp.overlay.OverlayBottomSheet
import top.yukonga.miuix.kmp.preference.ArrowPreference
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.utils.overScrollVertical
import top.yukonga.miuix.kmp.utils.scrollEndHaptic

private const val GENERATED_LICENSES_ASSET_PATH = "licenses/open_source_licenses.json"

internal enum class LicenseType(
    val spdxId: String,
    val displayName: String,
    val assetPath: String
) {
    APACHE_2_0(
        spdxId = "Apache-2.0",
        displayName = "Apache License 2.0",
        assetPath = "licenses/apache-2.0.txt"
    ),
    MIT(
        spdxId = "MIT",
        displayName = "MIT License",
        assetPath = "licenses/mit.txt"
    ),
    GPL_3_0_OR_LATER(
        spdxId = "GPL-3.0-or-later",
        displayName = "GNU General Public License v3.0",
        assetPath = "licenses/gpl-3.0.txt"
    );

    companion object {
        fun fromSpdxId(id: String): LicenseType? = entries.firstOrNull { it.spdxId.equals(id, ignoreCase = true) }
    }
}

internal data class OpenSourceLibrary(
    val id: String,
    val category: String,
    val name: String,
    val versionSummary: String,
    val artifacts: List<String>,
    val copyrightNotice: String,
    val homepageUrl: String,
    val licenses: List<LicenseType>
) {
    val licenseBadge: String
        get() = licenses.joinToString(" / ") { it.spdxId }
}

@Composable
internal fun OpenSourceLicensesScreen(
    snackbarHostState: SnackbarHostState,
    onShowMessage: (String) -> Unit,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val scrollBehavior = MiuixScrollBehavior()
    var libraries by remember { mutableStateOf<List<OpenSourceLibrary>>(emptyList()) }
    var selectedLibrary by remember { mutableStateOf<OpenSourceLibrary?>(null) }
    var selectedStandaloneLicense by remember { mutableStateOf<LicenseType?>(null) }

    // 构建期由 gradle/open-source-licenses.gradle.kts 自动生成 JSON，此处按需在 IO 线程读取
    LaunchedEffect(context) {
        libraries = loadOpenSourceLibraries(context)
    }

    val dependencyLibraries = remember(libraries) {
        libraries.filter { it.category == "dependency" }
    }
    val referenceLibraries = remember(libraries) {
        libraries.filter { it.category != "dependency" }
    }

    Scaffold(
        modifier = Modifier.fillMaxSize(),
        topBar = {
            TopAppBar(
                title = "第三方开源许可",
                navigationIcon = {
                    BackNavButton(onClick = onBack)
                },
                scrollBehavior = scrollBehavior
            )
        },
        snackbarHost = {
            SnackbarHost(state = snackbarHostState)
        }
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .scrollEndHaptic()
                .overScrollVertical()
                .nestedScroll(scrollBehavior.nestedScrollConnection),
            contentPadding = PaddingValues(
                start = 12.dp,
                end = 12.dp,
                top = innerPadding.calculateTopPadding() + 8.dp,
                bottom = innerPadding.calculateBottomPadding() + 24.dp
            ),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            overscrollEffect = null
        ) {
            item(key = "licenses_intro_card") {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    insideMargin = PaddingValues(16.dp)
                ) {
                    Text(
                        text = "本软件包含以下第三方开源组件与开源参考。",
                        style = MiuixTheme.textStyles.body2,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                    )
                }
            }

            if (dependencyLibraries.isNotEmpty()) {
                item(key = "libraries_section") {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        SmallTitle(
                            text = "开源组件（${dependencyLibraries.size}）",
                            insideMargin = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                        )
                        Card(
                            modifier = Modifier.fillMaxWidth(),
                            insideMargin = PaddingValues(0.dp)
                        ) {
                            dependencyLibraries.forEachIndexed { index, library ->
                                OpenSourceLibraryRow(
                                    library = library,
                                    onClick = { selectedLibrary = library }
                                )
                                if (index < dependencyLibraries.lastIndex) {
                                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                                }
                            }
                        }
                    }
                }
            }

            if (referenceLibraries.isNotEmpty()) {
                item(key = "references_section") {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        SmallTitle(
                            text = "源码参考与致谢（${referenceLibraries.size}）",
                            insideMargin = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                        )
                        Card(
                            modifier = Modifier.fillMaxWidth(),
                            insideMargin = PaddingValues(0.dp)
                        ) {
                            referenceLibraries.forEachIndexed { index, library ->
                                OpenSourceLibraryRow(
                                    library = library,
                                    onClick = { selectedLibrary = library }
                                )
                                if (index < referenceLibraries.lastIndex) {
                                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                                }
                            }
                        }
                    }
                }
            }

            item(key = "full_texts_section") {
                Column(modifier = Modifier.fillMaxWidth()) {
                    SmallTitle(
                        text = "许可证全文",
                        insideMargin = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                    )
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        insideMargin = PaddingValues(0.dp)
                    ) {
                        LicenseType.entries.forEachIndexed { index, licenseType ->
                            ArrowPreference(
                                title = licenseType.displayName,
                                summary = licenseType.spdxId,
                                onClick = { selectedStandaloneLicense = licenseType }
                            )
                            if (index < LicenseType.entries.lastIndex) {
                                HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                            }
                        }
                    }
                }
            }
        }

        OpenSourceLibraryDetailSheet(
            library = selectedLibrary,
            onDismiss = { selectedLibrary = null },
            onOpenHomepage = { url ->
                if (!openExternalUrl(context, url)) {
                    onShowMessage("无法打开浏览器")
                }
            }
        )

        StandaloneLicenseTextSheet(
            licenseType = selectedStandaloneLicense,
            onDismiss = { selectedStandaloneLicense = null }
        )
    }
}

@Composable
private fun OpenSourceLibraryRow(
    library: OpenSourceLibrary,
    onClick: () -> Unit
) {
    val colors = MiuixTheme.colorScheme
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = library.name,
                style = MiuixTheme.textStyles.headline1,
                fontWeight = FontWeight.Medium,
                color = colors.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = "${library.versionSummary} · ${library.copyrightNotice.lineSequence().first()}",
                style = MiuixTheme.textStyles.body2,
                color = colors.onSurfaceVariantSummary,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }

        Spacer(modifier = Modifier.width(12.dp))

        Box(
            modifier = Modifier
                .clip(RoundedCornerShape(8.dp))
                .background(colors.secondaryContainer)
                .padding(horizontal = 8.dp, vertical = 4.dp)
        ) {
            Text(
                text = library.licenseBadge,
                style = MiuixTheme.textStyles.footnote2,
                fontWeight = FontWeight.Medium,
                color = colors.onSecondaryContainer
            )
        }
    }
}

@Composable
private fun OpenSourceLibraryDetailSheet(
    library: OpenSourceLibrary?,
    onDismiss: () -> Unit,
    onOpenHomepage: (String) -> Unit
) {
    val context = LocalContext.current
    // 缓存最后一次选中的组件，避免退出动画期间内容瞬间消失导致闪烁
    var lastLibrary by remember { mutableStateOf(library) }
    if (library != null) {
        lastLibrary = library
    }

    var licenseContent by remember { mutableStateOf("") }
    LaunchedEffect(lastLibrary) {
        val target = lastLibrary ?: return@LaunchedEffect
        licenseContent = loadMergedLicenseText(context, target)
    }

    OverlayBottomSheet(
        show = library != null,
        onDismissRequest = onDismiss
    ) {
        val current = lastLibrary ?: return@OverlayBottomSheet
        val colors = MiuixTheme.colorScheme

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 12.dp)
                .navigationBarsPadding()
        ) {
            Text(
                text = current.name,
                style = MiuixTheme.textStyles.title3,
                fontWeight = FontWeight.SemiBold,
                color = colors.onSurface
            )

            Spacer(modifier = Modifier.height(6.dp))

            Text(
                text = "版本：${current.versionSummary}",
                style = MiuixTheme.textStyles.footnote1,
                color = colors.onSurfaceVariantSummary
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = current.copyrightNotice,
                style = MiuixTheme.textStyles.footnote1,
                color = colors.onSurfaceVariantSummary
            )

            Spacer(modifier = Modifier.height(12.dp))

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 160.dp, max = 360.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(colors.secondaryContainer)
                    .padding(12.dp)
                    .verticalScroll(rememberScrollState())
            ) {
                Text(
                    text = licenseContent.ifEmpty { "正在加载许可证文本…" },
                    style = MiuixTheme.textStyles.footnote2.copy(
                        fontFamily = FontFamily.Monospace,
                        lineHeight = 16.sp
                    ),
                    color = colors.onSecondaryContainer
                )
            }

            Spacer(modifier = Modifier.height(16.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                TextButton(
                    text = "关闭",
                    onClick = onDismiss,
                    modifier = Modifier.weight(1f)
                )
                TextButton(
                    text = "访问项目主页",
                    onClick = { onOpenHomepage(current.homepageUrl) },
                    modifier = Modifier.weight(1f),
                    colors = ButtonDefaults.textButtonColorsPrimary()
                )
            }

            Spacer(modifier = Modifier.height(8.dp))
        }
    }
}

@Composable
private fun StandaloneLicenseTextSheet(
    licenseType: LicenseType?,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    var lastLicense by remember { mutableStateOf(licenseType) }
    if (licenseType != null) {
        lastLicense = licenseType
    }

    var licenseContent by remember { mutableStateOf("") }
    LaunchedEffect(lastLicense) {
        val target = lastLicense ?: return@LaunchedEffect
        licenseContent = readAssetText(context, target.assetPath)
    }

    OverlayBottomSheet(
        show = licenseType != null,
        onDismissRequest = onDismiss
    ) {
        val current = lastLicense ?: return@OverlayBottomSheet
        val colors = MiuixTheme.colorScheme

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 12.dp)
                .navigationBarsPadding()
        ) {
            Text(
                text = current.displayName,
                style = MiuixTheme.textStyles.title3,
                fontWeight = FontWeight.SemiBold,
                color = colors.onSurface
            )

            Spacer(modifier = Modifier.height(12.dp))

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 200.dp, max = 420.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(colors.secondaryContainer)
                    .padding(12.dp)
                    .verticalScroll(rememberScrollState())
            ) {
                Text(
                    text = licenseContent.ifEmpty { "正在加载许可证文本…" },
                    style = MiuixTheme.textStyles.footnote2.copy(
                        fontFamily = FontFamily.Monospace,
                        lineHeight = 16.sp
                    ),
                    color = colors.onSecondaryContainer
                )
            }

            Spacer(modifier = Modifier.height(16.dp))

            TextButton(
                text = "关闭",
                onClick = onDismiss,
                modifier = Modifier.fillMaxWidth(),
                colors = ButtonDefaults.textButtonColorsPrimary()
            )

            Spacer(modifier = Modifier.height(8.dp))
        }
    }
}

private suspend fun loadOpenSourceLibraries(context: Context): List<OpenSourceLibrary> =
    withContext(Dispatchers.IO) {
        runCatching {
            val raw = context.assets.open(GENERATED_LICENSES_ASSET_PATH)
                .bufferedReader(Charsets.UTF_8)
                .use { it.readText() }
            val array = JSONArray(raw)
            buildList(array.length()) {
                for (i in 0 until array.length()) {
                    val obj = array.getJSONObject(i)
                    val artifactsArr = obj.optJSONArray("artifacts")
                    val artifacts = buildList {
                        if (artifactsArr != null) {
                            for (j in 0 until artifactsArr.length()) {
                                add(artifactsArr.getString(j))
                            }
                        }
                    }
                    val licensesArr = obj.optJSONArray("licenses")
                    val licenses = buildList {
                        if (licensesArr != null) {
                            for (j in 0 until licensesArr.length()) {
                                LicenseType.fromSpdxId(licensesArr.getString(j))?.let { add(it) }
                            }
                        }
                    }
                    add(
                        OpenSourceLibrary(
                            id = obj.getString("id"),
                            category = obj.optString("category", "dependency"),
                            name = obj.getString("name"),
                            versionSummary = obj.optString("versionSummary", ""),
                            artifacts = artifacts,
                            copyrightNotice = obj.optString("copyrightNotice", ""),
                            homepageUrl = obj.optString("homepageUrl", ""),
                            licenses = licenses
                        )
                    )
                }
            }
        }.getOrDefault(emptyList())
    }

private suspend fun loadMergedLicenseText(
    context: Context,
    library: OpenSourceLibrary
): String = withContext(Dispatchers.IO) {
    buildString {
        if (library.artifacts.isNotEmpty()) {
            appendLine("包含构件 / 来源 (${library.artifacts.size}):")
            library.artifacts.forEach { appendLine("  - $it") }
            appendLine()
        }
        appendLine(library.copyrightNotice)
        library.licenses.forEach { license ->
            appendLine()
            appendLine("========================================")
            appendLine()
            append(readAssetText(context, license.assetPath))
        }
    }
}

private suspend fun readAssetText(context: Context, assetPath: String): String =
    withContext(Dispatchers.IO) {
        runCatching {
            context.assets.open(assetPath).bufferedReader(Charsets.UTF_8).use { it.readText() }
        }.getOrElse { "无法加载许可证文件：$assetPath" }
    }
