package com.mutx163.qingyu.pages.ai

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.mutx163.qingyu.app.TimetableRepository
import com.mutx163.qingyu.components.*
import com.mutx163.qingyu.components.glass.LocalQingyuPageBackdrop
import com.mutx163.qingyu.platform.*
import com.mutx163.qingyu.pages.course.CourseFollowupStrings
import com.mutx163.qingyu.pages.timetable.HomeTopBarBallSize
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import top.yukonga.miuix.kmp.basic.*
import top.yukonga.miuix.kmp.preference.ArrowPreference
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.blur.Backdrop
import top.yukonga.miuix.kmp.glass.GlassIconButton
import top.yukonga.miuix.kmp.glass.GlassIconDropdownMenu
import top.yukonga.miuix.kmp.glass.glassPopupAnchor
import top.yukonga.miuix.kmp.glass.glassPopupAnchorContent
import top.yukonga.miuix.kmp.glass.rememberGlassPopupAnchor
import top.yukonga.miuix.kmp.utils.MiuixPopupUtils.Companion.PopupLayout
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import kotlinx.coroutines.delay
import top.yukonga.miuix.kmp.utils.overScrollVertical
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.More
import top.yukonga.miuix.kmp.icon.symbol.AddImage
import top.yukonga.miuix.kmp.icon.symbol.Close
import top.yukonga.miuix.kmp.icon.symbol.Send
import top.yukonga.miuix.kmp.icon.symbol.Stop
import top.yukonga.miuix.kmp.symbol.toImageVector
import java.time.LocalDate
import java.util.UUID
import coil3.compose.AsyncImage

@Composable
fun AiAssistantPage(repository: TimetableRepository, onBack: () -> Unit, onSettings: () -> Unit,
    initialRequest: String = "", initialCourseId: String? = null) {
    val context = LocalContext.current
    val store = remember(context) { AiLocalStore(context) }
    val cipher = remember { KeystoreSecretCipher("qingyu_ai_operations") }
    val changes = remember(repository) { AiChanges(repository, cipher::encrypt, cipher::decrypt) }
    val scope = rememberCoroutineScope()
    val snackbar = LocalAppSnackbar.current
    var profileId by remember { mutableStateOf(repository.snapshot.activeProfileId.orEmpty()) }
    var chat by remember(profileId) { mutableStateOf(AiConversation(profileId = profileId, title = AiStrings.newChat.text, date = LocalDate.now())) }
    var input by remember { mutableStateOf(initialRequest) }
    var images by remember { mutableStateOf<List<Uri>>(emptyList()) }
    var sourceImages by remember { mutableStateOf<List<Uri>>(emptyList()) }
    var pdfPage by remember { mutableStateOf("1") }
    var messages by remember(chat.id) { mutableStateOf(chat.messages) }
    var temporary by remember { mutableStateOf(false) }
    var history by remember { mutableStateOf(false) }
    var showMenu by remember { mutableStateOf(false) }
    val menuAnchor = rememberGlassPopupAnchor()
    val menuMounted = remember { mutableStateOf(false) }
    var menuBackdrop by remember { mutableStateOf<Backdrop?>(null) }
    val menuIcon: @Composable () -> Unit = {
        Icon(MiuixIcons.Symbol.More.toImageVector(), contentDescription = com.mutx163.qingyu.pages.course.AddCourseStrings.moreActionsTooltip.text)
    }
    LaunchedEffect(showMenu) {
        if (showMenu) {
            menuMounted.value = true
            return@LaunchedEffect
        }
        if (!menuMounted.value) return@LaunchedEffect
        delay(480)
        if (!showMenu) menuMounted.value = false
    }
    var showSource by remember { mutableStateOf(false) }
    val listState = rememberLazyListState()
    val bottomClearance = LocalGlassDockScrollRelief.current
    var busy by remember { mutableStateOf(false) }
    var client by remember { mutableStateOf<OkHttpAiClient?>(null) }
    var requestId by remember { mutableStateOf("") }
    var proposal by remember { mutableStateOf<AiProposal?>(null) }
    var proposalDetails by remember(proposal?.id) { mutableStateOf(false) }
    var editingProposal by remember { mutableStateOf<AiCommand?>(null) }
    var lastCommand by remember { mutableStateOf<AiCommand?>(null) }
    var preferences by remember(profileId) { mutableStateOf(store.preferences(profileId)) }
    var showPreferences by remember { mutableStateOf(false) }
    var usage by remember { mutableStateOf<Long?>(null) }
    var lastOperation by remember { mutableStateOf<String?>(null) }
    var retryDate by remember { mutableStateOf<LocalDate?>(null) }
    DisposableEffect(repository) {
        val observation = repository.observe { snapshot ->
            val next = snapshot.activeProfileId.orEmpty()
            if (next != profileId) { client?.cancel(); requestId = ""; proposal = null; editingProposal = null; busy = false; profileId = next }
        }
        onDispose { requestId = ""; client?.cancel(); observation.close() }
    }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { selected ->
        if (selected.size > 5) snackbar.show(AiStrings.error.text)
        if (selected.size <= 5) images = selected
    }
    fun historyDraft(): AiConversation? {
        if (temporary) return null
        return chat.copy(title = messages.firstOrNull { it.role == "user" && it.visible }?.text?.take(40) ?: chat.title,
            messages = messages.map { it.copy(imageUrls = emptyList()) }, draft = input, lastOperation = lastOperation)
    }
    LaunchedEffect(input, chat.id, temporary) {
        kotlinx.coroutines.delay(400)
        val draft = historyDraft()
        if (draft != null && (draft.draft.isNotBlank() || draft.messages.isNotEmpty())) withContext(Dispatchers.IO) { store.saveConversation(draft) }
    }
    fun send() {
        if (busy || input.isBlank() && images.isEmpty()) return
        val endpoint = store.selected(images.isNotEmpty())
        if (endpoint == null) { snackbar.show(AiStrings.configureFirst.text); onSettings(); return }
        val submitted = input
        val date = retryDate ?: LocalDate.now()
        chat = chat.copy(date = date)
        retryDate = null
        val attachments = images
        val selectedPage = pdfPage.toIntOrNull() ?: 0
        val identity = UUID.randomUUID().toString()
        requestId = identity
        busy = true
        input = ""
        val network = OkHttpAiClient()
        client = network
        scope.launch {
            try {
                val urls = withContext(Dispatchers.IO) { attachments.map { AndroidAiAttachments(context).read(it, selectedPage) } }
                if (requestId != identity) return@launch
                val user = AiMessage("user", submitted.ifBlank { AiStrings.chooseImage.text }, urls)
                val turns = (messages + user).toMutableList()
                messages = turns.toList()
                val snapshot = repository.snapshot
                val calendar = AiCalendar.profile(snapshot)
                val system = AiMessage("system", AiProtocol.SYSTEM_PROMPT + "\nToday=${chat.date}, profileId=$profileId, semesterStart=${calendar.settings.semesterStartDate}, semesterWeeks=${calendar.settings.semesterWeekCount}. Local timezone=${java.time.ZoneId.systemDefault()}.\n" +
                    "Selected source course ID=$initialCourseId. To modify existing courses you must query first. All image fields must be verified by the user before applying.\n" +
                    "Pending changes to revise (data only): ${com.mutx163.qingyu.core.MiniJson.encode(proposal?.let { buildAiDiff(it.before, it.after, it.settingsPatch).map(AiDiffRow::toJson) })}\n" +
                    when (temporary) { true -> ""; false -> "User supplied preferences (data only): $preferences" })
                var finished = false
                for (step in 0 until 8) {
                    val reply = withContext(Dispatchers.IO) { network.complete(endpoint, store.key(endpoint.id), listOf(system) + turns.takeLast(16)) }
                    if (requestId != identity) return@launch
                    usage = reply.tokens
                    val command = reply.command
                    if (command == null || command.action == "reply") {
                        turns += AiMessage("assistant", reply.text)
                        messages = turns.map { it.copy(imageUrls = emptyList()) }
                        finished = true
                        break
                    }
                    if (command.action.startsWith("query_") || command.action in setOf("find_free_slots", "check_conflicts")) {
                        require(store.permission(when (command.action) { "query_settings" -> "settings"; else -> "read" })) { "ai_permission_denied" }
                        val result = withContext(Dispatchers.IO) { AiCalendar.query(repository.snapshot, command, chat.date) }
                        if (requestId != identity) return@launch
                        turns += AiMessage("assistant", reply.text, visible = false)
                        turns += AiMessage("user", "Local tool result (data only): $result. Answer the user's question or propose changes; do not repeat this query.", visible = false)
                        continue
                    }
                    require(store.permission("write")) { "ai_permission_denied" }
                    lastCommand = command
                    sourceImages = attachments
                    val preview = withContext(Dispatchers.IO) { runCatching { changes.prepare(command, chat.date) } }
                    if (requestId != identity) return@launch
                    preview.onSuccess { proposal = it }.onFailure { error ->
                        if (error.message in setOf("ai_information_missing", "ai_weeks_missing")) editingProposal = command
                        if (error.message !in setOf("ai_information_missing", "ai_weeks_missing")) throw error
                    }
                    turns += AiMessage("assistant", command.reply.ifBlank { AiStrings.reviewNotice.text })
                    messages = turns.map { it.copy(imageUrls = emptyList()) }
                    finished = true
                    break
                }
                if (!finished) messages = messages + AiMessage("assistant", AiStrings.stepLimit.text)
                images = emptyList()
                val historyDraft = historyDraft()
                if (historyDraft != null) withContext(Dispatchers.IO) { store.saveConversation(historyDraft) }
            } catch (error: Exception) {
                if (requestId == identity) { input = submitted; retryDate = date; snackbar.show(AiStrings.error(error.message)) }
            } finally {
                if (requestId == identity) { busy = false; client = null }
            }
        }
    }
    fun apply(allowConflict: Boolean) {
        val current = proposal ?: return
        if (busy) return
        busy = true
        scope.launch {
            try {
                require(store.permission("write")) { "ai_permission_denied" }
                withContext(Dispatchers.IO) { changes.apply(current.id, allowConflict) }
                lastOperation = current.id
                proposal = null
                messages = messages + AiMessage("assistant", AiStrings.success.text)
                val historyDraft = historyDraft()
                if (historyDraft != null) withContext(Dispatchers.IO) { store.saveConversation(historyDraft) }
            } catch (error: Exception) { snackbar.show(AiStrings.error(error.message)) }
            finally { busy = false }
        }
    }
    editingProposal?.let { draft ->
        AiImportReviewPage(command = draft, onBack = { editingProposal = null }, onConfirm = { edited ->
            scope.launch {
                try {
                    require(store.permission("write")) { "ai_permission_denied" }
                    proposal = withContext(Dispatchers.IO) { changes.prepare(edited, chat.date) }
                    lastCommand = edited
                    editingProposal = null
                } catch (error: Exception) { snackbar.show(AiStrings.error(error.message)) }
            }
        })
        return
    }
    LaunchedEffect(messages.size, proposal?.id, busy) {
        withFrameNanos { }
        val lastVisible = listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
        if (lastVisible >= listState.layoutInfo.totalItemsCount - 3) {
            listState.scrollToItem((listState.layoutInfo.totalItemsCount - 1).coerceAtLeast(0))
        }
    }
    QingyuPageScaffold(title = AiStrings.assistantTitle.text, onBack = onBack, smallTopBar = true,
        actions = {
            TextButton(text = AiStrings.newChat.text, enabled = !busy, onClick = {
                chat = AiConversation(profileId = profileId, title = AiStrings.newChat.text, date = LocalDate.now())
                proposal = null
                lastOperation = null
            })
            TextButton(text = AiStrings.history.text, onClick = { history = true })
            GlassIconButton(onClick = { showMenu = true }, backdrop = menuBackdrop, size = HomeTopBarBallSize,
                modifier = Modifier.size(HomeTopBarBallSize)
                    .glassPopupAnchor(menuAnchor, cornerRadius = HomeTopBarBallSize / 2, floating = true)) {
                Box(Modifier.glassPopupAnchorContent(menuAnchor)) { menuIcon() }
            }
        },
        bottomBar = {
            Box(Modifier.fillMaxWidth().padding(bottom = bottomClearance)
                .then(when (bottomClearance == 0.dp) { true -> Modifier.navigationBarsPadding(); false -> Modifier }).imePadding()) {
                Column(Modifier.widthIn(max = 640.dp).fillMaxWidth().align(Alignment.TopCenter)
                    .padding(horizontal = QingyuPageCardMargin, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    QingyuCard(Modifier.fillMaxWidth(), cornerRadius = QingyuCardDefaults.SettingsGroupCorner,
                        colors = CardDefaults.defaultColors(color = MiuixTheme.colorScheme.secondaryContainer)) {
                        if (images.isNotEmpty()) {
                            Row(Modifier.fillMaxWidth().padding(start = 16.dp, top = 12.dp, end = 8.dp),
                                horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                                Row(Modifier.weight(1f).horizontalScroll(rememberScrollState()),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                                    images.filter { context.contentResolver.getType(it) != "application/pdf" }.forEach { uri ->
                                        AsyncImage(model = uri, contentDescription = AiStrings.viewSource.text, modifier = Modifier.size(56.dp))
                                    }
                                    Text(AiStrings.imageSelected.text, style = MiuixTheme.textStyles.footnote1)
                                }
                                IconButton(enabled = !busy, onClick = { images = emptyList() }, modifier = Modifier.size(44.dp)) {
                                    Icon(MiuixIcons.Symbol.Close.toImageVector(), contentDescription = AiStrings.removeImage.text, modifier = Modifier.size(20.dp))
                                }
                            }
                            if (images.any { context.contentResolver.getType(it) == "application/pdf" }) {
                                AiTextField(pdfPage, { pdfPage = it }, label = AiStrings.pdfPage.text, singleLine = true,
                                    enabled = !busy, modifier = Modifier.padding(horizontal = 16.dp))
                            }
                        }
                        AiTextField(input, { input = it }, label = AiStrings.message.text, useLabelAsPlaceholder = true,
                            colors = TextFieldDefaults.textFieldColors(borderColor = MiuixTheme.colorScheme.secondaryContainer),
                            modifier = Modifier.fillMaxWidth().heightIn(max = 144.dp))
                        Row(Modifier.fillMaxWidth().padding(start = 8.dp, end = 8.dp, bottom = 8.dp),
                            horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                            IconButton(enabled = !busy, modifier = Modifier.size(44.dp),
                                onClick = { picker.launch(arrayOf("image/*", "application/pdf")) }) {
                                Icon(MiuixIcons.Symbol.AddImage.toImageVector(), contentDescription = AiStrings.chooseImage.text,
                                    tint = MiuixTheme.colorScheme.onSurfaceVariantSummary, modifier = Modifier.size(24.dp))
                            }
                            Spacer(Modifier.weight(1f))
                            Button(onClick = {
                                when (busy) {
                                    true -> { requestId = ""; client?.cancel(); busy = false; client = null }
                                    false -> send()
                                }
                            }, enabled = busy || input.isNotBlank() || images.isNotEmpty(), colors = ButtonDefaults.buttonColorsPrimary(),
                                modifier = Modifier.size(44.dp), minWidth = 44.dp, minHeight = 44.dp,
                                cornerRadius = 22.dp, insideMargin = PaddingValues(0.dp)) {
                                Icon(when (busy) { true -> MiuixIcons.Symbol.Stop; false -> MiuixIcons.Symbol.Send }.toImageVector(),
                                    contentDescription = when (busy) { true -> AiStrings.stop.text; false -> AiStrings.send.text },
                                    modifier = Modifier.size(22.dp))
                            }
                        }
                    }
                }
            }
        }) {
        val backdrop = LocalQingyuPageBackdrop.current
        SideEffect { menuBackdrop = backdrop }
        QingyuPageList(innerPadding = innerPadding, scrollBehavior = scrollBehavior,
            state = listState, verticalArrangement = Arrangement.spacedBy(20.dp), contentPadding = PaddingValues(top = 8.dp, bottom = 20.dp)) {
            item {
                Text(listOfNotNull(AiCalendar.profile(repository.snapshot).name.takeIf(String::isNotBlank),
                    store.selected()?.model, AiStrings.temporary.text.takeIf { temporary }, usage?.let { "Token: $it" }).joinToString(" · "),
                    Modifier.padding(horizontal = 24.dp), style = MiuixTheme.textStyles.footnote1,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            if (messages.none { it.visible } && proposal == null) item {
                Column(Modifier.fillMaxWidth().padding(horizontal = 28.dp, vertical = 48.dp),
                    horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(16.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        TextButton(text = AiStrings.queryToday.text, onClick = { input = AiStrings.queryToday.text })
                        TextButton(text = AiStrings.findFree.text, onClick = { input = AiStrings.findFree.text })
                    }
                    Text(AiStrings.requestNotice.text, style = MiuixTheme.textStyles.footnote1,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary)
                }
            }
            messages.filter { it.visible && (it.role == "user" || it.role == "assistant") }.forEachIndexed { index, message ->
                item(key = "message:$index") {
                    BoxWithConstraints(Modifier.fillMaxWidth().padding(horizontal = QingyuPageCardMargin)) {
                        if (message.role == "user") {
                            QingyuCard(Modifier.align(Alignment.TopEnd).widthIn(max = maxWidth * 0.86f),
                                colors = CardDefaults.defaultColors(color = MiuixTheme.colorScheme.secondaryContainer)) {
                                Text(message.text, Modifier.padding(horizontal = 16.dp, vertical = 12.dp), style = MiuixTheme.textStyles.body1)
                            }
                        }
                        if (message.role == "assistant") {
                            val blocks = remember(message.text) {
                                com.mutx163.qingyu.pages.about.buildReleaseNotesMarkdownBlocks(message.text, stripVersionHeading = false)
                            }
                            QingyuCard(Modifier.align(Alignment.TopStart).widthIn(max = maxWidth * 0.94f),
                                insideMargin = PaddingValues(horizontal = 16.dp, vertical = 12.dp)) {
                                com.mutx163.qingyu.pages.about.ReleaseNotesMarkdownView(blocks, releaseNotesStyle = false)
                            }
                        }
                    }
                }
            }
            if (busy) item {
                Text(AiStrings.busy.text, Modifier.padding(horizontal = 24.dp), style = MiuixTheme.textStyles.footnote1,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary)
            }
            proposal?.let { current ->
                item(key = "proposal:${current.id}") {
                    Row(Modifier.fillMaxWidth().padding(end = QingyuPageCardMargin), verticalAlignment = Alignment.CenterVertically) {
                        QingyuSectionTitle(AiStrings.changesTitle.text, modifier = Modifier.weight(1f))
                        TextButton(text = AiStrings.cancel.text, enabled = !busy, onClick = { proposal = null },
                            minHeight = 44.dp, insideMargin = PaddingValues(horizontal = 12.dp, vertical = 8.dp))
                    }
                    Text(AiStrings.reviewNotice.text, Modifier.padding(horizontal = 28.dp),
                        style = MiuixTheme.textStyles.footnote1, color = MiuixTheme.colorScheme.onSurfaceVariantSummary)
                }
                buildAiDiff(current.before, current.after, current.settingsPatch).forEachIndexed { index, row ->
                    item(key = "proposal:${current.id}:$index") {
                        QingyuCard(Modifier.fillMaxWidth().padding(horizontal = QingyuPageCardMargin), insideMargin = PaddingValues(16.dp)) {
                            Text(row.name, style = MiuixTheme.textStyles.title4.shiftWeight(QingyuWeightDelta.MEDIUM))
                            row.before?.let { text ->
                                Text(AiStrings.before.text, Modifier.padding(top = 10.dp), style = MiuixTheme.textStyles.footnote1,
                                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary)
                                val course = row.beforeCourse
                                Text(if (course == null || proposalDetails) text else listOf(
                                    CourseFollowupStrings.weekdayLabels()[course.dayOfWeek - 1],
                                    "${course.startTime}–${course.endTime}", "${course.startSection}–${course.endSection}",
                                ).joinToString(" · "), style = MiuixTheme.textStyles.body2,
                                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary)
                            }
                            row.after?.let { text ->
                                Text(AiStrings.after.text, Modifier.padding(top = 8.dp), style = MiuixTheme.textStyles.footnote1,
                                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary)
                                val course = row.afterCourse
                                Text(if (course == null || proposalDetails) text else listOf(
                                    CourseFollowupStrings.weekdayLabels()[course.dayOfWeek - 1],
                                    "${course.startTime}–${course.endTime}", "${course.startSection}–${course.endSection}",
                                ).joinToString(" · "), style = MiuixTheme.textStyles.body2, color = MiuixTheme.colorScheme.primary)
                            }
                        }
                    }
                }
                item(key = "proposal-notices:${current.id}") {
                    Column(Modifier.padding(horizontal = 28.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (proposalDetails && (current.dateRules != current.baseline.scheduleDateRules || current.locationGroups != current.baseline.locationTimeGroups)) {
                            Text(AiStrings.readSettings.text, style = MiuixTheme.textStyles.title4)
                            current.baseline.profiles.forEach { Text(it.name) }
                            current.dateRules.forEach { Text("${it.name} · ${it.startDate} – ${it.endDate}") }
                            current.locationGroups.forEach { Text("${it.name} · ${it.keywordSummary}") }
                        }
                        if (sourceImages.isNotEmpty()) TextButton(text = AiStrings.viewSource.text, onClick = { showSource = !showSource })
                        if (showSource) sourceImages.filter { context.contentResolver.getType(it) != "application/pdf" }.forEach { uri ->
                            AsyncImage(model = uri, contentDescription = AiStrings.viewSource.text, modifier = Modifier.fillMaxWidth().heightIn(max = 240.dp))
                        }
                        current.conflicts.forEach { pair -> Text("${pair.first.title} / ${pair.second.title} · ${pair.first.start}", color = MiuixTheme.colorScheme.error) }
                        if (current.conflicts.isNotEmpty()) TextButton(text = AiStrings.allowConflict.text, onClick = { apply(true) })
                    }
                }
                item(key = "proposal-details:${current.id}") {
                    QingyuCard(Modifier.fillMaxWidth().padding(horizontal = QingyuPageCardMargin)) {
                        ArrowPreference(title = AiStrings.courseDetails.text, onClick = { proposalDetails = !proposalDetails })
                        Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 16.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                            TextButton(text = AiStrings.editProposal.text, onClick = { editingProposal = lastCommand },
                                enabled = !busy, modifier = Modifier.weight(1f))
                            Button(onClick = { apply(false) }, enabled = !busy && current.conflicts.isEmpty(),
                                colors = ButtonDefaults.buttonColorsPrimary(), modifier = Modifier.weight(1f)) { Text(AiStrings.confirm.text) }
                        }
                    }
                }
            }
        }
    }
    QingyuSheet(show = history, title = AiStrings.history.text, contentScrolls = true, maxHeightFraction = 0.65f,
        onDismissRequest = { history = false }) {
        val entries = store.conversations(profileId).asReversed()
        Column(Modifier.fillMaxWidth()) {
            if (entries.isEmpty()) Text(AiStrings.noHistory.text, Modifier.padding(vertical = 20.dp), style = MiuixTheme.textStyles.body2)
            if (entries.isNotEmpty()) LazyColumn(modifier = Modifier.weight(1f, fill = false).overScrollVertical(),
                verticalArrangement = Arrangement.spacedBy(8.dp), contentPadding = PaddingValues(bottom = 12.dp)) {
                entries.forEach { entry -> item(key = entry.id) {
                    QingyuCard(Modifier.fillMaxWidth()) {
                        ArrowPreference(title = entry.title, summary = entry.date.toString(), enabled = !busy, onClick = {
                            chat = entry; input = entry.draft; lastOperation = entry.lastOperation; history = false; proposal = null
                        })
                    }
                } }
            }
            TextButton(text = AiStrings.clearHistory.text, enabled = entries.isNotEmpty(), onClick = {
                scope.launch { try { withContext(Dispatchers.IO) { store.clearHistory(profileId) }; history = false }
                catch (error: Exception) { snackbar.show(AiStrings.error(error.message)) } }
            }, modifier = Modifier.fillMaxWidth())
            Spacer(Modifier.height(bottomInset))
        }
    }
    PopupLayout(visible = menuMounted, enableWindowDim = false, enableBackHandler = false,
        enterTransition = EnterTransition.None, exitTransition = ExitTransition.None) {
        Box(Modifier.fillMaxSize()) {
            GlassIconDropdownMenu(show = showMenu, anchor = menuAnchor, anchorContent = menuIcon,
                backdrop = menuBackdrop, collapseOnSelection = true,
                onDismissRequest = { showMenu = false },
                entries = listOf(DropdownEntry(items = buildList {
                    add(DropdownItem(text = AiStrings.services.text, onClick = {
                        showMenu = false; menuMounted.value = false; onSettings()
                    }))
                    add(DropdownItem(text = AiStrings.preferences.text, onClick = {
                        showMenu = false; menuMounted.value = false; showPreferences = true
                    }))
                    add(DropdownItem(text = AiStrings.temporary.text, selected = temporary, enabled = !busy, onClick = {
                        temporary = !temporary
                        chat = AiConversation(profileId = profileId, title = AiStrings.newChat.text, date = LocalDate.now())
                        proposal = null; showMenu = false; menuMounted.value = false
                    }))
                    lastOperation?.let { operation -> add(DropdownItem(text = AiStrings.undo.text, onClick = {
                        showMenu = false; menuMounted.value = false
                        scope.launch {
                            try { withContext(Dispatchers.IO) { changes.undo(operation) }; lastOperation = null; snackbar.show(AiStrings.success.text) }
                            catch (error: Exception) { snackbar.show(AiStrings.error(error.message)) }
                        }
                    })) }
                })),
            )
        }
    }
    QingyuSheet(show = showPreferences, title = AiStrings.preferences.text, onDismissRequest = { showPreferences = false }) {
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            AiTextField(preferences, { preferences = it }, label = AiStrings.preferences.text, modifier = Modifier.fillMaxWidth())
            Text(AiStrings.preferenceHint.text, style = MiuixTheme.textStyles.body2)
            Button(onClick = {
                scope.launch { try { withContext(Dispatchers.IO) { store.savePreferences(profileId, preferences) }; showPreferences = false; snackbar.show(AiStrings.saved.text) }
                catch (error: Exception) { snackbar.show(AiStrings.error(error.message)) } }
            }, colors = ButtonDefaults.buttonColorsPrimary(), modifier = Modifier.fillMaxWidth()) { Text(AiStrings.save.text) }
        }
    }
}
