package com.aistudio.rakanstudio.ui.screens

import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.aistudio.rakanstudio.R
import com.aistudio.rakanstudio.data.model.ConstitutionChapter
import com.aistudio.rakanstudio.ui.theme.*
import com.aistudio.rakanstudio.ui.viewmodel.ConstitutionTab
import com.aistudio.rakanstudio.ui.viewmodel.ConstitutionViewModel

@Composable
fun ConstitutionScreen(
    viewModel: ConstitutionViewModel,
    onBack: () -> Unit,
) {
    val tab by viewModel.selectedTab.collectAsStateWithLifecycle()
    val chapterSlug by viewModel.selectedChapterSlug.collectAsStateWithLifecycle()
    val searchQuery by viewModel.searchQuery.collectAsStateWithLifecycle()
    val searchHits by viewModel.searchHits.collectAsStateWithLifecycle()
    val notes by viewModel.allNotes.collectAsStateWithLifecycle()
    val ledgerEntries by viewModel.ledgerEntries.collectAsStateWithLifecycle()
    val checkStates by viewModel.checkStates.collectAsStateWithLifecycle()

    BackHandler(enabled = chapterSlug != null) {
        viewModel.openChapter(null)
    }

    val room = viewModel.room

    com.aistudio.rakanstudio.ui.components.GridBackdrop {
    Scaffold(
        containerColor = androidx.compose.ui.graphics.Color.Transparent,
        contentWindowInsets = WindowInsets.safeDrawing,
        topBar = {
            Surface(
                color = ObsidianNight.copy(alpha = 0.92f),
                border = BorderStroke(1.dp, BorderWarm),
            ) {
                Column {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .statusBarsPadding()
                            .heightIn(min = 56.dp)
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                "غرفة الدستور",
                                style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                                color = PaperText,
                            )
                            Text(
                                "الإصدار ${room.version} · ${room.chapters.size} فصلًا · حفظ محلي",
                                style = MaterialTheme.typography.bodySmall,
                                color = CyanBright,
                            )
                        }
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = SurfaceDark,
                            border = BorderStroke(1.dp, BorderWarmStrong),
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .clickable {
                                    if (chapterSlug != null) viewModel.openChapter(null) else onBack()
                                }
                                .testTag("constitution_back_button"),
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                Text(
                                    text = if (chapterSlug != null) "الفصول" else "العودة إلى راكان",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = PaperText,
                                )
                            }
                        }
                    }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState())
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        ConstitutionTab.entries.forEach { t ->
                            val selected = tab == t
                            Surface(
                                shape = RoundedCornerShape(999.dp),
                                color = if (selected) AmberPrimary else SurfaceDark,
                                border = BorderStroke(1.dp, if (selected) AmberPrimary else BorderWarm),
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .clip(RoundedCornerShape(999.dp))
                                    .clickable {
                                        viewModel.selectTab(t)
                                        if (t != ConstitutionTab.CHAPTERS) viewModel.openChapter(null)
                                    },
                            ) {
                                Box(
                                    contentAlignment = Alignment.Center,
                                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                                ) {
                                    Text(
                                        text = t.label,
                                        style = MaterialTheme.typography.labelMedium.copy(
                                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                        ),
                                        color = if (selected) AmberOnPrimary else PaperSoft,
                                    )
                                }
                            }
                        }
                    }
                    HorizontalDivider(color = BorderWarm)
                }
            }
        },
    ) { padding ->
        Box(modifier = Modifier.fillMaxSize().padding(padding)) {
            when (tab) {
                ConstitutionTab.CHAPTERS -> {
                    val activeChapter = chapterSlug?.let { slug -> room.chapters.find { it.slug == slug } }
                    if (activeChapter != null) {
                        ChapterReaderView(
                            chapter = activeChapter,
                            chapters = room.chapters,
                            notes = notes.filter { it.chapterSlug == activeChapter.slug },
                            onOpenChapter = { viewModel.openChapter(it) },
                            onAddNote = { viewModel.addNote(activeChapter.slug, it) },
                            onDeleteNote = { viewModel.deleteNote(it) },
                        )
                    } else {
                        ChaptersTocView(viewModel, onOpenChapter = { viewModel.openChapter(it) })
                    }
                }
                ConstitutionTab.CHECKS -> ChecksTabView(room.checks, checkStates) { k, cur ->
                    viewModel.toggleCheck(k, cur)
                }
                ConstitutionTab.LEDGER -> LedgerTabView(
                    seeds = room.ledgerSeeds,
                    humanEntries = ledgerEntries,
                    onAdd = { k, t, b -> viewModel.addLedgerEntry(k, t, b) },
                    onDelete = { viewModel.deleteLedgerEntry(it) },
                )
                ConstitutionTab.MAP -> MapTabView(room.suggestions)
                ConstitutionTab.SEARCH -> SearchTabView(
                    query = searchQuery,
                    hits = searchHits,
                    snippetProvider = { ch -> viewModel.constitutionRepo.snippetFor(ch, searchQuery) },
                    onQueryChange = { viewModel.updateSearch(it) },
                    onOpenChapter = { viewModel.openChapter(it) },
                )
                ConstitutionTab.BRIEF -> BriefTabView(
                    fullText = remember { viewModel.constitutionRepo.buildFullExport() },
                    letterText = remember { viewModel.constitutionRepo.buildLetterExport() },
                )
            }
        }
    }
    }
}

@Composable
private fun ChaptersTocView(
    viewModel: ConstitutionViewModel,
    onOpenChapter: (String) -> Unit,
) {
    val room = viewModel.room
    LazyColumn(
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item {
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = SurfaceNight2,
                border = BorderStroke(1.dp, BorderBrass),
            ) {
                Text(
                    text = stringResource(R.string.local_storage_notice),
                    style = MaterialTheme.typography.bodySmall,
                    color = MistWarm,
                    modifier = Modifier.padding(12.dp),
                )
            }
        }
        room.parts.forEach { part ->
            item {
                Spacer(Modifier.height(6.dp))
                Text(part.title, style = MaterialTheme.typography.titleLarge, color = BrassGold)
                Text(part.subtitle, style = MaterialTheme.typography.bodySmall, color = MistWarm)
            }
            val partChapters = room.chapters.filter { it.partSlug == part.slug }
            items(partChapters, key = { it.slug }) { ch ->
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = SurfaceNight2,
                    border = BorderStroke(1.dp, BorderBrass),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .clickable { onOpenChapter(ch.slug) },
                ) {
                    Row(
                        modifier = Modifier.padding(14.dp),
                        verticalAlignment = Alignment.Top,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Text(
                            text = "%02d".format(ch.order),
                            style = MaterialTheme.typography.titleMedium.copy(fontFamily = OutfitLatin),
                            color = BrassGold,
                        )
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(ch.title, style = MaterialTheme.typography.titleMedium, color = PaperCream)
                            Text(ch.summary, style = MaterialTheme.typography.bodySmall, color = MistWarm)
                            Text("${ch.minutes} دقائق قراءة", style = MaterialTheme.typography.labelMedium, color = AmberPrimary)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ChapterReaderView(
    chapter: ConstitutionChapter,
    chapters: List<ConstitutionChapter>,
    notes: List<com.aistudio.rakanstudio.data.local.ChapterNoteEntity>,
    onOpenChapter: (String) -> Unit,
    onAddNote: (String) -> Unit,
    onDeleteNote: (String) -> Unit,
) {
    val idx = chapters.indexOfFirst { it.slug == chapter.slug }
    val prev = chapters.getOrNull(idx - 1)
    val next = chapters.getOrNull(idx + 1)
    var noteDraft by remember { mutableStateOf("") }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Surface(
            shape = RoundedCornerShape(18.dp),
            color = PaperCream,
        ) {
            Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(chapter.kicker, style = MaterialTheme.typography.labelMedium, color = BrassDeep)
                Text(chapter.title, style = MaterialTheme.typography.headlineMedium, color = InkDark)
                Text(chapter.summary, style = MaterialTheme.typography.bodyMedium, color = InkDark.copy(alpha = 0.78f))
                HorizontalDivider(color = InkDark.copy(alpha = 0.14f))
                MarkdownBody(chapter.body)
            }
        }

        // Prev / Next pager
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (prev != null) {
                OutlinedButton(
                    onClick = { onOpenChapter(prev.slug) },
                    modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                    border = BorderStroke(1.dp, BorderBrass),
                ) {
                    Text("السابق", color = PaperCream)
                }
            }
            if (next != null) {
                Button(
                    onClick = { onOpenChapter(next.slug) },
                    modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = BrassGold, contentColor = InkDark),
                ) {
                    Text("التالي: ${next.title}", maxLines = 1)
                }
            }
        }

        // Local Chapter Notes
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = SurfaceNight2,
            border = BorderStroke(1.dp, BorderBrass),
        ) {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("ملاحظاتك على هذا الفصل (${notes.size})", style = MaterialTheme.typography.titleMedium, color = BrassGold)
                OutlinedTextField(
                    value = noteDraft,
                    onValueChange = { noteDraft = it },
                    label = { Text("اكتب ملاحظة تُحفظ محليًا") },
                    modifier = Modifier.fillMaxWidth(),
                    minLines = 2,
                )
                Button(
                    onClick = {
                        if (noteDraft.trim().length >= 2) {
                            onAddNote(noteDraft)
                            noteDraft = ""
                        }
                    },
                    modifier = Modifier.heightIn(min = 48.dp).testTag("add_chapter_note_button"),
                    colors = ButtonDefaults.buttonColors(containerColor = AmberPrimary, contentColor = AmberOnPrimary),
                ) {
                    Text("حفظ الملاحظة")
                }
                notes.forEach { n ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(SurfaceNight3)
                            .padding(10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(n.body, style = MaterialTheme.typography.bodyMedium, color = PaperCream, modifier = Modifier.weight(1f))
                        IconButton(onClick = { onDeleteNote(n.id) }) {
                            Icon(Icons.Outlined.Delete, contentDescription = "حذف الملاحظة", tint = AccentBlood)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MarkdownBody(raw: String) {
    val lines = remember(raw) { raw.split("\n") }
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        for (line in lines) {
            val trimmed = line.trim()
            when {
                trimmed.isEmpty() -> Spacer(Modifier.height(4.dp))
                trimmed.startsWith("### ") -> Text(trimmed.removePrefix("### "), style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold), color = InkDark)
                trimmed.startsWith("## ") -> Text(trimmed.removePrefix("## "), style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold), color = InkDark)
                trimmed.startsWith("# ") -> Text(trimmed.removePrefix("# "), style = MaterialTheme.typography.headlineMedium, color = InkDark)
                trimmed.startsWith("> ") -> Surface(color = InkDark.copy(alpha = 0.08f), shape = RoundedCornerShape(8.dp)) {
                    Text(trimmed.removePrefix("> "), style = MaterialTheme.typography.bodyMedium, color = BrassDeep, modifier = Modifier.padding(10.dp))
                }
                trimmed.startsWith("- ") || trimmed.startsWith("* ") -> Text("• ${trimmed.drop(2)}", style = MaterialTheme.typography.bodyMedium, color = InkDark)
                else -> Text(trimmed.replace("**", ""), style = MaterialTheme.typography.bodyLarge, color = InkDark)
            }
        }
    }
}

@Composable
private fun ChecksTabView(
    checks: List<com.aistudio.rakanstudio.data.model.ConstitutionCheck>,
    states: Map<String, Boolean>,
    onToggle: (String, Boolean) -> Unit,
) {
    LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item {
            Text("علامات الفهم قبل الإرسال", style = MaterialTheme.typography.headlineMedium, color = PaperCream)
            Text("تُحفظ علاماتك محليًا على الجهاز (${states.values.count { it }} / ${checks.size}).", style = MaterialTheme.typography.bodySmall, color = BrassGold)
        }
        items(checks, key = { it.key }) { item ->
            val checked = states[item.key] == true
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = if (checked) SurfaceNight3 else SurfaceNight2,
                border = BorderStroke(1.dp, if (checked) BrassGold else BorderBrass),
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .clickable { onToggle(item.key, checked) },
            ) {
                Row(
                    modifier = Modifier.padding(14.dp),
                    verticalAlignment = Alignment.Top,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Checkbox(
                        checked = checked,
                        onCheckedChange = { onToggle(item.key, checked) },
                        colors = CheckboxDefaults.colors(checkedColor = BrassGold, checkmarkColor = InkDark),
                    )
                    Column(Modifier.weight(1f)) {
                        Text(item.label, style = MaterialTheme.typography.titleMedium, color = PaperCream)
                        Text(item.detail, style = MaterialTheme.typography.bodySmall, color = MistWarm)
                    }
                }
            }
        }
    }
}

@Composable
private fun LedgerTabView(
    seeds: List<com.aistudio.rakanstudio.data.model.ConstitutionLedgerSeed>,
    humanEntries: List<com.aistudio.rakanstudio.data.local.LedgerEntryEntity>,
    onAdd: (String, String, String) -> Unit,
    onDelete: (String) -> Unit,
) {
    var kind by remember { mutableStateOf("note") }
    var title by remember { mutableStateOf("") }
    var body by remember { mutableStateOf("") }

    LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item {
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = SurfaceNight2,
                border = BorderStroke(1.dp, BorderBrass),
            ) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("إضافة بصمة إلى السجل", style = MaterialTheme.typography.titleMedium, color = BrassGold)
                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf("note" to "ملاحظة", "wound" to "جرح", "question" to "سؤال", "fingerprint" to "بصمة").forEach { (k, lbl) ->
                            FilterChip(selected = kind == k, onClick = { kind = k }, label = { Text(lbl) })
                        }
                    }
                    OutlinedTextField(value = title, onValueChange = { title = it }, label = { Text("العنوان") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = body, onValueChange = { body = it }, label = { Text("النص") }, minLines = 2, modifier = Modifier.fillMaxWidth())
                    Button(
                        onClick = {
                            if (title.trim().length >= 2 && body.trim().length >= 2) {
                                onAdd(kind, title, body)
                                title = ""
                                body = ""
                            }
                        },
                        modifier = Modifier.heightIn(min = 48.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = AmberPrimary, contentColor = AmberOnPrimary),
                    ) {
                        Text("إضافة للسجل")
                    }
                }
            }
        }
        items(humanEntries, key = { it.id }) { e ->
            Surface(shape = RoundedCornerShape(12.dp), color = SurfaceNight3, border = BorderStroke(1.dp, AmberPrimary.copy(alpha = 0.5f))) {
                Row(Modifier.padding(14.dp), verticalAlignment = Alignment.Top) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text("${e.kind} · بصمتك المحلية", style = MaterialTheme.typography.labelMedium, color = AmberPrimary)
                        Text(e.title, style = MaterialTheme.typography.titleMedium, color = PaperCream)
                        Text(e.body, style = MaterialTheme.typography.bodySmall, color = PaperSoft)
                    }
                    IconButton(onClick = { onDelete(e.id) }) {
                        Icon(Icons.Outlined.Delete, contentDescription = "حذف", tint = AccentBlood)
                    }
                }
            }
        }
        items(seeds, key = { "${it.sortOrder}_${it.title}" }) { s ->
            Surface(shape = RoundedCornerShape(12.dp), color = SurfaceNight2, border = BorderStroke(1.dp, BorderBrass)) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("${s.kind} · بذرة الدستور", style = MaterialTheme.typography.labelMedium, color = BrassGold)
                    Text(s.title, style = MaterialTheme.typography.titleMedium, color = PaperCream)
                    Text(s.body, style = MaterialTheme.typography.bodySmall, color = MistWarm)
                }
            }
        }
    }
}

@Composable
private fun MapTabView(suggestions: List<com.aistudio.rakanstudio.data.model.HouseSuggestion>) {
    LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item {
            Text("بيوت ممكنة، لا قرار محرك", style = MaterialTheme.typography.headlineMedium, color = PaperCream)
            Text("من يحوّل هذا الرسم إلى عقيدة قبل خطة الدمج فقد عصى أول سطر فيه.", style = MaterialTheme.typography.bodySmall, color = BrassGold)
        }
        items(suggestions, key = { it.code }) { h ->
            Surface(shape = RoundedCornerShape(14.dp), color = SurfaceNight2, border = BorderStroke(1.dp, BorderBrass)) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(h.code, style = MaterialTheme.typography.labelLarge.copy(fontFamily = FontFamily.Monospace), color = AmberPrimary)
                        Text(h.repo, style = MaterialTheme.typography.labelSmall, color = MistWarm)
                    }
                    Text(h.title, style = MaterialTheme.typography.titleMedium, color = PaperCream)
                    Text(h.duty, style = MaterialTheme.typography.bodySmall, color = PaperSoft)
                }
            }
        }
    }
}

@Composable
private fun SearchTabView(
    query: String,
    hits: List<ConstitutionChapter>,
    snippetProvider: (ConstitutionChapter) -> String,
    onQueryChange: (String) -> Unit,
    onOpenChapter: (String) -> Unit,
) {
    Column(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        OutlinedTextField(
            value = query,
            onValueChange = onQueryChange,
            label = { Text("ابحث في النص المحفوظ (مثلاً: مزامنة، هاتف، خشبة)") },
            leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null) },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        if (query.isNotBlank()) {
            Text("${hits.size} نتيجة لـ «$query»", style = MaterialTheme.typography.bodySmall, color = BrassGold)
        }
        LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(hits, key = { it.slug }) { ch ->
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = SurfaceNight2,
                    border = BorderStroke(1.dp, BorderBrass),
                    modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable { onOpenChapter(ch.slug) },
                ) {
                    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(ch.kicker, style = MaterialTheme.typography.labelMedium, color = BrassGold)
                        Text(ch.title, style = MaterialTheme.typography.titleSmall, color = PaperCream)
                        Text(snippetProvider(ch), style = MaterialTheme.typography.bodySmall, color = MistWarm)
                    }
                }
            }
        }
    }
}

@Composable
private fun BriefTabView(fullText: String, letterText: String) {
    val clipboard = LocalClipboardManager.current
    val context = LocalContext.current
    var showFull by remember { mutableStateOf(false) }
    var copiedNotice by remember { mutableStateOf("") }
    val active = if (showFull) fullText else letterText

    Column(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text("النص الذي يُلصق في نموذج التخطيط", style = MaterialTheme.typography.titleLarge, color = PaperCream)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(selected = !showFull, onClick = { showFull = false }, label = { Text("الرسالة") })
            FilterChip(selected = showFull, onClick = { showFull = true }, label = { Text("النص الكامل (١٧ فصلًا)") })
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(
                onClick = {
                    clipboard.setText(AnnotatedString(active))
                    copiedNotice = "تم النسخ إلى الحافظة"
                },
                modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                colors = ButtonDefaults.buttonColors(containerColor = AmberPrimary, contentColor = AmberOnPrimary),
            ) {
                Icon(Icons.Outlined.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text("نسخ")
            }
            OutlinedButton(
                onClick = {
                    val intent = Intent(Intent.ACTION_SEND).apply {
                        type = "text/plain"
                        putExtra(Intent.EXTRA_TEXT, active)
                    }
                    context.startActivity(Intent.createChooser(intent, "مشاركة التكليف"))
                },
                modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                border = BorderStroke(1.dp, BorderBrass),
            ) {
                Icon(Icons.Outlined.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text("مشاركة", color = PaperCream)
            }
        }
        if (copiedNotice.isNotEmpty()) {
            Text(copiedNotice, color = BrassGold, style = MaterialTheme.typography.labelMedium)
        }
        Surface(
            modifier = Modifier.weight(1f).fillMaxWidth(),
            shape = RoundedCornerShape(14.dp),
            color = SurfaceNight2,
            border = BorderStroke(1.dp, BorderBrass),
        ) {
            Text(
                text = active,
                style = MaterialTheme.typography.bodySmall,
                color = PaperSoft,
                modifier = Modifier.verticalScroll(rememberScrollState()).padding(14.dp),
            )
        }
    }
}
