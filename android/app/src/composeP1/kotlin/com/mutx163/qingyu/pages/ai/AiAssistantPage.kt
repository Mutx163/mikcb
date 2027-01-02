package com.mutx163.qingyu.pages.ai

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.mutx163.qingyu.app.TimetableRepository
import com.mutx163.qingyu.components.*
import com.mutx163.qingyu.components.glass.LocalQingyuPageBackdrop
import com.mutx163.qingyu.platform.*
import com.mutx163.qingyu.pages.course.AddCourseStrings
import com.mutx163.qingyu.pages.import.ImportStrings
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
import top.yukonga.miuix.kmp.glass.GlassDialog
import top.yukonga.miuix.kmp.glass.glassPopupAnchor
import top.yukonga.miuix.kmp.glass.glassPopupAnchorContent
import top.yukonga.miuix.kmp.glass.rememberGlassPopupAnchor
import top.yukonga.miuix.kmp.utils.MiuixPopupUtils.Companion.PopupLayout
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import kotlinx.coroutines.delay
import top.yukonga.miuix.kmp.utils.overScrollVertical
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Add
import top.yukonga.miuix.kmp.icon.symbol.Clock
import top.yukonga.miuix.kmp.icon.symbol.MessagesFill
import top.yukonga.miuix.kmp.icon.symbol.More
import top.yukonga.miuix.kmp.icon.symbol.AddImage
import top.yukonga.miuix.kmp.icon.symbol.Close
import top.yukonga.miuix.kmp.icon.symbol.Send
import top.yukonga.miuix.kmp.icon.symbol.Stop
import top.yukonga.miuix.kmp.symbol.toImageVector
import coil3.compose.AsyncImage

@Composable
fun AiAssistantPage(repository: TimetableRepository, onBack: () -> Unit, onSettings: () -> Unit,
    initialRequest: String = "", initialCourseId: String? = null, session: AiSessionViewModel) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val store = remember(context) { AiLocalStore(context) }
    var serviceRevision by remember { mutableIntStateOf(0) }
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) serviceRevision += 1
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    val cipher = remember { KeystoreSecretCipher("qingyu_ai_operations") }
    val changes = remember(repository) { AiChanges(repository, cipher::encrypt, cipher::decrypt) }
    val scope = rememberCoroutineScope()
    val snackbar = LocalAppSnackbar.current
    var profileId by remember { mutableStateOf(repository.snapshot.activeProfileId.orEmpty()) }
    var chat by session::chat
    var input by session::input
    LaunchedEffect(initialRequest) { if (initialRequest.isNotBlank() && input.isBlank()) input = initialRequest }
    var images by session::attachments
    var pdfPage by session::pdfPage
    var messages by session::messages
    var temporary by session::temporary
    var history by remember { mutableStateOf(false) }
    var clearHistoryTarget by remember { mutableStateOf<Pair<String, String>?>(null) }
    var clearingHistory by remember { mutableStateOf(false) }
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
    var operationReceipt by remember(chat.id) { mutableStateOf<AiOperationFact?>(null) }
    val listState = rememberLazyListState()
    val listDragged = listState.interactionSource.collectIsDraggedAsState()
    var followLatest by remember(chat.id) { mutableStateOf(true) }
    var composerHeight by remember { mutableIntStateOf(0) }
    var voiceActive by remember(chat.id) { mutableStateOf(false) }
    val bottomClearance = LocalGlassDockScrollRelief.current
    val busy = session.busy
    var preferences by remember(profileId, temporary) { mutableStateOf(if (temporary) "" else store.preferences(profileId)) }
    var showPreferences by remember { mutableStateOf(false) }
    var lastOperation by session::lastOperation
    LaunchedEffect(session.error) { session.error?.let { snackbar.show(AiStrings.error(it)); session.error = null } }
    DisposableEffect(repository) {
        val observation = repository.observe { snapshot ->
            val next = snapshot.activeProfileId.orEmpty()
            if (next != profileId) profileId = next
        }
        onDispose { observation.close() }
    }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { selected ->
        if (selected.isEmpty()) return@rememberLauncherForActivityResult
        val combined = (images + selected).distinct()
        if (combined.size > 5) { snackbar.show(AiStrings.attachmentLimit.text); return@rememberLauncherForActivityResult }
        images = combined
    }
    val fileGateway = remember(context) { AndroidImportDocumentReader(context) }
    val attachmentInfo = remember(images) { images.map { uri ->
        Triple(uri, fileGateway.displayName(uri) ?: uri.lastPathSegment.orEmpty(),
            context.contentResolver.getType(uri).orEmpty())
    } }
    LaunchedEffect(input, messages, chat.id, temporary) { session.saveDraft() }
    DisposableEffect(session) { onDispose { session.flushDraft() } }
    fun send() {
        if (busy || voiceActive || input.isBlank() && images.isEmpty()) return
        val endpoint = store.selected(images.isNotEmpty())
        if (endpoint == null) { snackbar.show(AiStrings.configureFirst.text); onSettings(); return }
        val submitted = input
        val attachments = images
        val selectedPage = pdfPage.toIntOrNull() ?: 0
        val applicationContext = context.applicationContext
        val descriptions = attachmentInfo.map { (_, name, mimeType) ->
            AiAttachmentInfo(name, mimeType, selectedPage.takeIf { mimeType == "application/pdf" })
        }
        followLatest = true
        session.submit(endpoint, AiMessage("user", submitted.ifBlank { AiStrings.readAttachment.text }, attachments = descriptions), initialCourseId) {
            attachments.map { AndroidAiAttachments(applicationContext).read(it, selectedPage) }
        }
    }
    LaunchedEffect(chat.id, listState) {
        var userScrolling = false
        snapshotFlow { Triple(listDragged.value, listState.isScrollInProgress, listState.canScrollForward) }
            .collect { (dragged, scrolling, canScrollForward) ->
                if (dragged) userScrolling = true
                if (userScrolling) followLatest = !canScrollForward
                if (!dragged && !scrolling) userScrolling = false
            }
    }
    LaunchedEffect(chat.id, messages.size, chat.operations.size, busy, composerHeight) {
        withFrameNanos { }
        if (!followLatest || listState.isScrollInProgress) return@LaunchedEffect
        listState.scrollToItem((listState.layoutInfo.totalItemsCount - 1).coerceAtLeast(0))
        listState.layoutInfo.visibleItemsInfo.lastOrNull()?.let { item ->
            listState.scrollBy((item.size + listState.layoutInfo.afterContentPadding).toFloat())
        }
    }
    val emptyChat = messages.none { it.visible } && chat.operations.isEmpty() && !busy
    val endpoint = remember(serviceRevision, images.isNotEmpty(), chat.operations.size) { store.selected(images.isNotEmpty()) }
    val operationsByPosition = chat.operations.groupBy { it.messageCount ?: messages.size }
    QingyuPageScaffold(title = AiStrings.assistantTitle.text, onBack = onBack, smallTopBar = true,
        actions = {
            QingyuGlassIconButton(contentDescription = AiStrings.newChat.text,
                icon = MiuixIcons.Symbol.Add.toImageVector(), enabled = !busy, onClick = {
                session.newChat(profileId)
                lastOperation = null
            })
            QingyuGlassIconButton(contentDescription = AiStrings.history.text,
                icon = MiuixIcons.Symbol.Clock.toImageVector(), onClick = { history = true })
            GlassIconButton(onClick = { showMenu = true }, backdrop = menuBackdrop, size = HomeTopBarBallSize,
                modifier = Modifier.size(HomeTopBarBallSize)
                    .glassPopupAnchor(menuAnchor, cornerRadius = HomeTopBarBallSize / 2, floating = true)) {
                Box(Modifier.glassPopupAnchorContent(menuAnchor)) { menuIcon() }
            }
        },
        bottomBar = {
            BoxWithConstraints(Modifier.fillMaxWidth().onSizeChanged { composerHeight = it.height }
                .windowInsetsPadding(WindowInsets(bottom = bottomClearance).union(WindowInsets.ime)
                    .union(WindowInsets.navigationBars).union(WindowInsets.displayCutout.only(WindowInsetsSides.Horizontal)))) {
                Column(Modifier.widthIn(max = 640.dp).fillMaxWidth().align(Alignment.TopCenter)
                    .heightIn(max = minOf(360.dp, maxHeight * 0.65f))
                    .padding(horizontal = QingyuPageCardMargin, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    QingyuCard(Modifier.fillMaxWidth(), cornerRadius = QingyuCardDefaults.SettingsGroupCorner,
                        colors = CardDefaults.defaultColors(color = MiuixTheme.colorScheme.secondaryContainer)) {
                        LazyColumn(Modifier.fillMaxWidth().weight(1f, fill = false)) {
                            item(key = "editor") {
                                Column {
                                    if (images.isNotEmpty()) {
                                        Text(AiStrings.attachmentsCount.filled("count", images.size),
                                            Modifier.padding(start = 16.dp, top = 12.dp), style = MiuixTheme.textStyles.footnote1,
                                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary)
                                        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(8.dp),
                                            horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                            attachmentInfo.forEach { (uri, name, mimeType) ->
                                                QingyuCard(colors = CardDefaults.defaultColors(color = MiuixTheme.colorScheme.surface)) {
                                                    Row(Modifier.padding(start = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                                                        if (mimeType != "application/pdf") AsyncImage(model = uri, contentDescription = name, modifier = Modifier.size(48.dp))
                                                        Column(Modifier.widthIn(max = 144.dp).padding(horizontal = 8.dp)) {
                                                            Text(name, style = MiuixTheme.textStyles.footnote1, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                                            if (mimeType == "application/pdf") Text(AiStrings.attachmentPdfPage.filled("page", pdfPage), style = MiuixTheme.textStyles.footnote2,
                                                                color = MiuixTheme.colorScheme.onSurfaceVariantSummary)
                                                        }
                                                        IconButton(enabled = !busy, onClick = { images = images.filterNot { it == uri } }, modifier = Modifier.size(44.dp)) {
                                                            Icon(MiuixIcons.Symbol.Close.toImageVector(), contentDescription = "${AiStrings.removeImage.text} · $name", modifier = Modifier.size(20.dp))
                                                        }
                                                    }
                                                }
                                            }
                                        }
                                        if (attachmentInfo.any { it.third == "application/pdf" }) {
                                            AiTextField(pdfPage, { pdfPage = it }, label = AiStrings.pdfPage.text, singleLine = true,
                                                enabled = !busy, modifier = Modifier.padding(horizontal = 16.dp))
                                            Text(AiStrings.pdfPageHint.text, Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                                                style = MiuixTheme.textStyles.footnote1, color = MiuixTheme.colorScheme.onSurfaceVariantSummary)
                                        }
                                    }
                                    AiTextField(input, { input = it }, label = AiStrings.message.text, useLabelAsPlaceholder = true,
                                        colors = TextFieldDefaults.textFieldColors(borderColor = MiuixTheme.colorScheme.secondaryContainer),
                                        maxLines = 4, modifier = Modifier.fillMaxWidth().heightIn(max = 144.dp))
                                }
                            }
                        }
                        Row(Modifier.fillMaxWidth().padding(start = 8.dp, end = 8.dp, bottom = 8.dp),
                            horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                            IconButton(enabled = !busy && !voiceActive, modifier = Modifier.size(44.dp),
                                onClick = { picker.launch(arrayOf("image/*", "application/pdf")) }) {
                                Icon(MiuixIcons.Symbol.AddImage.toImageVector(), contentDescription = AiStrings.chooseImage.text,
                                    tint = MiuixTheme.colorScheme.onSurfaceVariantSummary, modifier = Modifier.size(24.dp))
                            }
                            Row(Modifier.weight(1f).horizontalScroll(rememberScrollState()),
                                verticalAlignment = Alignment.CenterVertically) {
                                val voiceConversationId = chat.id
                                key(voiceConversationId) {
                                    AiVoiceButton(enabled = !busy, onText = { text ->
                                        if (session.chat.id == voiceConversationId) input = listOf(input, text).filter(String::isNotBlank).joinToString("\n")
                                    }, onSettings = onSettings, onActiveChange = { voiceActive = it })
                                }
                            }
                            Button(onClick = {
                                when (busy) {
                                    true -> session.stop()
                                    false -> send()
                                }
                            }, enabled = busy || !voiceActive && (input.isNotBlank() || images.isNotEmpty()), colors = ButtonDefaults.buttonColorsPrimary(),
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
                    endpoint?.model, AiStrings.temporary.text.takeIf { temporary }).joinToString(" · "),
                    Modifier.padding(horizontal = 24.dp), style = MiuixTheme.textStyles.footnote1,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            if (endpoint == null) item {
                QingyuCard(Modifier.fillMaxWidth().padding(horizontal = QingyuPageCardMargin),
                    insideMargin = PaddingValues(16.dp)) {
                    Text(AiStrings.configureFirst.text, style = MiuixTheme.textStyles.body1)
                    Spacer(Modifier.height(12.dp))
                    Button(onClick = onSettings, colors = ButtonDefaults.buttonColorsPrimary()) {
                        Text(AiStrings.configureService.text)
                    }
                }
            }
            if (emptyChat && input.isEmpty() && endpoint != null) item {
                Column(Modifier.fillMaxWidth().padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(20.dp)) {
                    Icon(MiuixIcons.Symbol.MessagesFill.toImageVector(), contentDescription = null,
                        tint = MiuixTheme.colorScheme.primary, modifier = Modifier.size(44.dp))
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                        verticalArrangement = Arrangement.spacedBy(8.dp), maxItemsInEachRow = 2) {
                        listOf(AiStrings.queryToday.text, AiStrings.findFree.text,
                            AddCourseStrings.editCourseTitle.text, ImportStrings.courseImportTitle.text).forEach { prompt ->
                            TextButton(text = prompt, onClick = { if (input.isEmpty()) input = prompt })
                        }
                    }
                }
            }
            if (emptyChat) item {
                Text(AiStrings.requestNotice.text, Modifier.padding(horizontal = 24.dp),
                    style = MiuixTheme.textStyles.footnote1, color = MiuixTheme.colorScheme.onSurfaceVariantSummary)
            }
            (0..messages.size).forEach { index ->
                operationsByPosition[index].orEmpty().forEach { fact ->
                    item(key = "operation:${fact.operationId}") {
                        QingyuCard(Modifier.fillMaxWidth().padding(horizontal = QingyuPageCardMargin),
                            onClick = { operationReceipt = fact }, insideMargin = PaddingValues(16.dp)) {
                            Text(fact.title, style = MiuixTheme.textStyles.body1,
                                maxLines = 2, overflow = TextOverflow.Ellipsis)
                            Text(fact.summary, Modifier.padding(top = 6.dp), style = MiuixTheme.textStyles.body2,
                                color = MiuixTheme.colorScheme.onSurfaceVariantSummary)
                        }
                    }
                }
                val message = messages.getOrNull(index) ?: return@forEach
                if (!message.visible || message.role !in setOf("user", "assistant")) return@forEach
                item(key = "message:$index") {
                    BoxWithConstraints(Modifier.fillMaxWidth().padding(horizontal = QingyuPageCardMargin)) {
                        if (message.role == "user") {
                            QingyuCard(Modifier.align(Alignment.TopEnd).widthIn(max = maxWidth * 0.86f),
                                colors = CardDefaults.defaultColors(color = MiuixTheme.colorScheme.secondaryContainer)) {
                                Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Text(message.text, style = MiuixTheme.textStyles.body1)
                                    message.attachments.forEach { attachment ->
                                        Text(attachment.description, style = MiuixTheme.textStyles.footnote1,
                                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary)
                                    }
                                }
                            }
                        }
                        if (message.role == "assistant") {
                            val receipt = message.kind == AiMessageKind.OPERATION_RECEIPT
                            val blocks = remember(message.text, receipt) {
                                com.mutx163.qingyu.pages.about.buildReleaseNotesMarkdownBlocks(
                                    if (receipt) AiStrings.success.text else message.text, stripVersionHeading = false)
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
        }
    }
    QingyuSheet(show = operationReceipt != null, title = AiStrings.operationResult.text,
        onDismissRequest = { operationReceipt = null }) {
        operationReceipt?.let { fact ->
            Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(AiStrings.operationTitle(fact.toolName), style = MiuixTheme.textStyles.body1)
                fact.targets.forEach { target -> Text(target.description, style = MiuixTheme.textStyles.body2) }
                if (fact.targets.isEmpty() && fact.requestText.isNotBlank()) Text(fact.requestText, style = MiuixTheme.textStyles.body2)
                Text(fact.summary, style = MiuixTheme.textStyles.body2)
                fact.steps.forEach { (label, status) -> Text("$label · $status", style = MiuixTheme.textStyles.body2) }
                fact.outcomes["importedCount"]?.let { count ->
                    Text(AiStrings.importedCourses.filled("count", count), style = MiuixTheme.textStyles.body2)
                }
            }
        }
    }
    QingyuSheet(show = history, title = AiStrings.history.text, contentScrolls = true, maxHeightFraction = 0.65f,
        onDismissRequest = { history = false }) {
        val entries = store.conversations(profileId).asReversed()
        val historyListState = rememberLazyListState()
        val canScrollHistory = historyListState.canScrollBackward || historyListState.canScrollForward
        Column(Modifier.fillMaxWidth()) {
            if (entries.isEmpty()) Text(AiStrings.noHistory.text, Modifier.padding(vertical = 20.dp), style = MiuixTheme.textStyles.body2)
            if (entries.isNotEmpty()) LazyColumn(
                state = historyListState,
                userScrollEnabled = canScrollHistory,
                modifier = Modifier.weight(1f, fill = false).overScrollVertical(isEnabled = { canScrollHistory }),
                verticalArrangement = Arrangement.spacedBy(8.dp), contentPadding = PaddingValues(bottom = 12.dp)) {
                entries.forEach { entry -> item(key = entry.id) {
                    QingyuCard(Modifier.fillMaxWidth()) {
                        ArrowPreference(title = entry.title, summary = entry.date.toString(), enabled = !busy, onClick = {
                            session.switchChat(entry); lastOperation = entry.lastOperation; history = false
                        })
                    }
                } }
            }
            TextButton(text = AiStrings.clearHistory.text, enabled = entries.isNotEmpty() && !busy,
                colors = ButtonDefaults.textButtonColors(textColor = MiuixTheme.colorScheme.error), onClick = {
                clearHistoryTarget = profileId to AiCalendar.profile(repository.snapshot).name
                history = false
            }, modifier = Modifier.fillMaxWidth())
            Spacer(Modifier.height(bottomInset))
        }
    }
    var clearingTarget by remember { mutableStateOf(clearHistoryTarget) }
    if (clearHistoryTarget != null) clearingTarget = clearHistoryTarget
    GlassDialog(backdrop = LocalQingyuPageBackdrop.current, show = clearHistoryTarget != null,
        title = AiStrings.clearHistory.text, summary = AiStrings.clearHistoryBody.filled("name", clearingTarget?.second.orEmpty()),
        onDismissRequest = { if (!clearingHistory) clearHistoryTarget = null }) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Button(onClick = { clearHistoryTarget = null }, enabled = !clearingHistory, modifier = Modifier.weight(1f)) { Text(AiStrings.cancel.text) }
            Button(enabled = !busy && !clearingHistory, modifier = Modifier.weight(1f),
                colors = ButtonDefaults.buttonColors(color = MiuixTheme.colorScheme.error, contentColor = MiuixTheme.colorScheme.onError),
                onClick = {
                    val target = checkNotNull(clearHistoryTarget)
                    clearingHistory = true
                    scope.launch {
                        try {
                            withContext(Dispatchers.IO) { store.clearHistory(target.first) }
                            if (session.chat.profileId == target.first) session.clearConversation()
                            clearHistoryTarget = null
                        } catch (error: java.io.IOException) { snackbar.show(AiStrings.error(error.message)) }
                        finally { clearingHistory = false }
                    }
                }) { Text(AiStrings.delete.text) }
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
                    add(DropdownItem(text = AiStrings.preferences.text, enabled = !temporary, onClick = {
                        showMenu = false; menuMounted.value = false; showPreferences = true
                    }))
                    add(DropdownItem(text = AiStrings.temporary.text, selected = temporary, enabled = !busy, onClick = {
                        session.newChat(temporary = !temporary)
                        showMenu = false; menuMounted.value = false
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
