package com.vedantinvest.app.ui.screens

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CreateNewFolder
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.FolderShared
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.OpenInNew
import androidx.compose.material.icons.outlined.RemoveCircleOutline
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavHostController
import com.vedantinvest.app.BuildConfig
import com.vedantinvest.app.data.Files
import com.vedantinvest.app.data.FolderRepository
import com.vedantinvest.app.data.FolderTarget
import com.vedantinvest.app.data.SharedFolders
import com.vedantinvest.app.data.StoredDocument
import com.vedantinvest.app.domain.displayDay
import com.vedantinvest.app.domain.matches
import com.vedantinvest.app.ui.LocalAppState
import com.vedantinvest.app.ui.Routes
import com.vedantinvest.app.ui.SubScreen
import com.vedantinvest.app.ui.components.Badge
import com.vedantinvest.app.ui.components.ConfirmDialog
import com.vedantinvest.app.ui.components.EmptyState
import com.vedantinvest.app.ui.components.ErrorText
import com.vedantinvest.app.ui.components.Field
import com.vedantinvest.app.ui.components.Loading
import com.vedantinvest.app.ui.components.SearchField
import com.vedantinvest.app.ui.components.SectionCard
import com.vedantinvest.app.ui.components.TextPromptDialog
import com.vedantinvest.app.ui.components.Tone
import com.vedantinvest.app.ui.components.open
import com.vedantinvest.app.ui.components.rememberRunner
import com.vedantinvest.app.ui.components.shareText

/** Each client's policies and documents together, and a link to share them with the client */
@Composable
fun ClientFoldersScreen(nav: NavHostController, modifier: Modifier) {
    val app = LocalAppState.current
    val user by app.user.collectAsStateWithLifecycle()
    val folders by app.folders.collectAsStateWithLifecycle()
    val policies by app.policies.collectAsStateWithLifecycle()
    val runner = rememberRunner()
    var query by rememberSaveable { mutableStateOf("") }
    var creating by remember { mutableStateOf(false) }
    var crossSell by rememberSaveable { mutableStateOf(false) }

    val shown = folders.items.filter { query.isBlank() || it.name.contains(query.trim(), ignoreCase = true) }
    val filed = folders.items.flatMap { it.policyIds }.toSet()
    val unfiled = policies.items.count { it.id !in filed }

    Box(modifier.fillMaxSize()) {
        LazyColumn(contentPadding = PaddingValues(16.dp, 16.dp, 16.dp, 96.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    androidx.compose.material3.FilterChip(selected = !crossSell, onClick = { crossSell = false }, label = { Text("Folders") })
                    androidx.compose.material3.FilterChip(selected = crossSell, onClick = { crossSell = true }, label = { Text("Cross-sell ideas") })
                }
            }
            if (crossSell) {
                crossSellList(nav, query, { query = it })
                return@LazyColumn
            }
            item { SearchField(query, { query = it }, "Search folders") }
            item { Text("${folders.items.size} folders · $unfiled policies not in a folder", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium) }
            item { ErrorText(folders.error) }
            when {
                folders.loading -> item { Loading() }
                shown.isEmpty() -> item { EmptyState("No folders", "Create a folder for a client and add their policies.", Icons.Outlined.FolderShared) }
                else -> items(shown, key = { it.id }) { folder ->
                    SectionCard(onClick = { nav.navigate(Routes.folder(folder.id)) }) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(folder.name, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                            if (folder.shareToken != null) Badge("Shared", Tone.Success)
                        }
                        Text(
                            "${folder.policyIds.size} ${if (folder.policyIds.size == 1) "policy" else "policies"} · ${folder.documents.size} documents",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
        ExtendedFloatingActionButton(
            onClick = { creating = true },
            icon = { Icon(Icons.Outlined.CreateNewFolder, null) },
            text = { Text("New folder") },
            modifier = Modifier.align(Alignment.BottomEnd).padding(16.dp),
        )
    }
    if (creating) {
        TextPromptDialog("New client folder", "Client name", "Create", onDismiss = { creating = false }, onConfirm = { name ->
            creating = false
            runner.run("Folder created") { FolderRepository.fileInFolder(FolderTarget.New(name), emptyList(), folders.items, user) }
        })
    }
}

@Composable
fun ClientFolderScreen(id: String, nav: NavHostController, modifier: Modifier) {
    val app = LocalAppState.current
    val user by app.user.collectAsStateWithLifecycle()
    val folders by app.folders.collectAsStateWithLifecycle()
    val policies by app.policies.collectAsStateWithLifecycle()
    val lapsed by app.lapsed.collectAsStateWithLifecycle()
    val folder = folders.items.firstOrNull { it.id == id }
    val runner = rememberRunner()
    val context = LocalContext.current
    var menu by remember { mutableStateOf(false) }
    var renaming by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf(false) }
    var adding by remember { mutableStateOf(false) }
    var removingDoc by remember { mutableStateOf<StoredDocument?>(null) }

    val upload = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        val f = folder ?: return@rememberLauncherForActivityResult
        if (uri == null) return@rememberLauncherForActivityResult
        val picked = Files.describe(context, uri)
        runner.run("Document uploaded", "Failed to upload the document") {
            val uploaded = Files.uploadClientFolderDocument(context, picked, f.id)
            FolderRepository.addDocument(
                f.id,
                StoredDocument(uploaded.fileName, uploaded.fileId, uploaded.downloadURL, uploaded.fileType, uploaded.fileSize, java.util.Date(), user?.displayName),
            )
        }
    }

    SubScreen(
        folder?.name ?: "Client folder",
        onBack = { nav.popBackStack() },
        modifier = modifier,
        actions = {
            if (folder != null) {
                IconButton(onClick = { menu = true }) { Icon(Icons.Outlined.MoreVert, "More actions") }
                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                    DropdownMenuItem(text = { Text("Rename") }, leadingIcon = { Icon(Icons.Outlined.Edit, null) }, onClick = { menu = false; renaming = true })
                    DropdownMenuItem(text = { Text("Delete folder") }, leadingIcon = { Icon(Icons.Outlined.Delete, null) }, onClick = { menu = false; deleting = true })
                }
            }
        },
    ) { padding ->
        if (folder == null) {
            if (folders.loading) Loading(Modifier.padding(padding)) else EmptyState("Folder not found", modifier = Modifier.padding(padding))
            return@SubScreen
        }
        val active = policies.items.filter { it.id in folder.policyIds }
        val lapsedHere = lapsed.items.filter { it.id in folder.policyIds && active.none { a -> a.id == it.id } }
        LazyColumn(Modifier.fillMaxSize().padding(padding), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item {
                SectionCard(title = "Share with the client") {
                    if (folder.shareToken != null) {
                        val link = "${BuildConfig.API_BASE_URL}/share/${folder.shareToken}"
                        Text("Anyone with the link sees the policies' details, dates and PDFs, never premium, commission, contact details or notes.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(link, style = MaterialTheme.typography.bodySmall)
                        folder.sharedAt?.let { Text("Shared ${it.displayDay()}${folder.sharedByName?.let { n -> " by $n" }.orEmpty()}", style = MaterialTheme.typography.bodySmall) }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(onClick = { context.shareText("Your policies with Vedant Invest & Insure: $link") }) { Text("Send link") }
                            TextButton(onClick = { runner.run("Link stopped") { SharedFolders.stopSharing(folder.id) } }) { Text("Stop sharing") }
                        }
                    } else {
                        Text("Not shared. A link lets the client see their policies and download the PDFs.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                        OutlinedButton(onClick = { runner.run("Link created") { SharedFolders.share(folder.id, user) } }) { Text("Create link") }
                    }
                }
            }
            item {
                SectionCard(title = "Policies", action = { TextButton(onClick = { adding = true }) { Text("Add") } }) {
                    if (active.isEmpty() && lapsedHere.isEmpty()) Text("No policies yet", color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            items(active, key = { it.id }) { policy ->
                Box {
                    PolicyCard(policy) { nav.navigate(Routes.policy(policy.id)) }
                    IconButton(
                        onClick = { runner.run("Removed from the folder") { FolderRepository.removePolicy(folder, policy.id) } },
                        modifier = Modifier.align(Alignment.BottomEnd),
                    ) { Icon(Icons.Outlined.RemoveCircleOutline, "Remove from folder") }
                }
            }
            items(lapsedHere, key = { "lapsed-" + it.id }) { policy ->
                SectionCard {
                    Text(policy.policyholderName, style = MaterialTheme.typography.titleMedium)
                    Text("${policy.policyNumber} · lapsed ${policy.lapsedAt.displayDay()}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            // Products the client doesn't have with us yet, to pitch as tasks
            item {
                FolderCrossSell(
                    folderId = folder.id,
                    members = active + lapsedHere,
                    lapsedIds = lapsedHere.map { it.id }.toSet(),
                    tasks = app.allTasks.collectAsStateWithLifecycle().value.items,
                    onPitch = { product -> nav.navigate(Routes.newTask(folderId = folder.id, product = product)) },
                    onOpenTask = { id -> nav.navigate(Routes.task(id)) },
                )
            }
            item {
                SectionCard(title = "Documents", action = { TextButton(onClick = { upload.launch(arrayOf("*/*")) }) { Text("Upload") } }) {
                    if (folder.documents.isEmpty()) Text("KYC, GST certificates and other client documents go here.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    folder.documents.forEach { doc ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(doc.fileName)
                                Text(listOfNotNull(doc.uploadedByName, doc.uploadedAt?.displayDay()).joinToString(" · "), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            IconButton(onClick = { context.open(doc.downloadURL) }) { Icon(Icons.Outlined.OpenInNew, "Open ${doc.fileName}") }
                            IconButton(onClick = { removingDoc = doc }) { Icon(Icons.Outlined.Delete, "Delete ${doc.fileName}") }
                        }
                    }
                }
            }
        }

        if (renaming) {
            TextPromptDialog("Rename folder", "Folder name", "Save", initial = folder.name, onDismiss = { renaming = false }, onConfirm = { name ->
                renaming = false
                runner.run("Folder renamed") { FolderRepository.rename(folder.id, name) }
            })
        }
        if (deleting) {
            ConfirmDialog(
                "Delete ${folder.name}?", "The folder, its shared link and the documents uploaded to it are deleted. Its policies stay.", "Delete",
                destructive = true,
                onDismiss = { deleting = false },
                onConfirm = {
                    deleting = false
                    runner.run("Folder deleted", onDone = { nav.popBackStack() }) { FolderRepository.delete(folder) }
                },
            )
        }
        removingDoc?.let { doc ->
            ConfirmDialog("Delete ${doc.fileName}?", "The file is deleted for good.", "Delete", destructive = true, onDismiss = { removingDoc = null }, onConfirm = {
                removingDoc = null
                runner.run("Document deleted") { FolderRepository.removeDocument(folder, doc) }
            })
        }
        if (adding) {
            var filter by rememberSaveable { mutableStateOf("") }
            var chosen by remember { mutableStateOf(setOf<String>()) }
            val inOther = folders.items.filter { it.id != folder.id }.flatMap { f -> f.policyIds.map { it to f.name } }.toMap()
            AlertDialog(
                onDismissRequest = { adding = false },
                title = { Text("Add policies") },
                text = {
                    Column(Modifier.heightIn(max = 480.dp).verticalScroll(rememberScrollState())) {
                        Field("Search policies", filter, { filter = it })
                        policies.items.filter { it.id !in folder.policyIds && filter.isNotBlank() && it.matches(filter) }.take(40).forEach { p ->
                            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                                Checkbox(checked = p.id in chosen, onCheckedChange = { chosen = if (it) chosen + p.id else chosen - p.id })
                                Column {
                                    Text(p.policyholderName)
                                    Text(
                                        "${p.policyNumber}${inOther[p.id]?.let { " · moves from $it" }.orEmpty()}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                        }
                        if (filter.isBlank()) Text("Search by name, number or vehicle.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                },
                confirmButton = {
                    TextButton(enabled = chosen.isNotEmpty(), onClick = {
                        adding = false
                        val ids = chosen.toList()
                        runner.run("Added to ${folder.name}") { FolderRepository.fileInFolder(FolderTarget.Existing(folder.id), ids, folders.items, user) }
                    }) { Text("Add ${chosen.size}") }
                },
                dismissButton = { TextButton(onClick = { adding = false }) { Text("Cancel") } },
            )
        }
    }
}

/** Inside a folder: products held, and the products to pitch (related ones first) with a Pitch button */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
private fun FolderCrossSell(
    folderId: String,
    members: List<com.vedantinvest.app.data.Policy>,
    lapsedIds: Set<String>,
    tasks: List<com.vedantinvest.app.data.Task>,
    onPitch: (String) -> Unit,
    onOpenTask: (String) -> Unit,
) {
    val profile = remember(members, lapsedIds) { com.vedantinvest.app.domain.crossSellProfile(members, lapsedIds) }
    val open = remember(tasks, folderId) { com.vedantinvest.app.domain.openCrossSellTasks(tasks, folderId) }
    var showAll by rememberSaveable { mutableStateOf(false) }
    val suggested = profile.opportunities.filter { it.suggestedBy.isNotEmpty() || it.lapsed }
    val shown = if (showAll || suggested.isEmpty()) profile.opportunities else suggested
    SectionCard(title = "Cross-sell") {
        Text(
            "Has with us: ${profile.owned.joinToString(", ", transform = { com.vedantinvest.app.domain.displayProductType(it) }).ifEmpty { "nothing active" }}",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        shown.forEach { o -> PitchRow(o, open[o.product], { onPitch(o.product) }, onOpenTask) }
        if (suggested.isNotEmpty() && suggested.size < profile.opportunities.size) {
            TextButton(onClick = { showAll = !showAll }) {
                Text(if (showAll) "Show suggested only" else "Show all ${profile.opportunities.size} products they don't have")
            }
        }
    }
}

@Composable
private fun PitchRow(
    o: com.vedantinvest.app.domain.CrossSellOpportunity,
    openTask: com.vedantinvest.app.data.Task?,
    onPitch: () -> Unit,
    onOpenTask: (String) -> Unit,
) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(com.vedantinvest.app.domain.displayProductType(o.product), style = MaterialTheme.typography.bodyLarge)
            com.vedantinvest.app.domain.opportunityReason(o).takeIf { it.isNotEmpty() }?.let {
                Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        if (openTask != null) {
            TextButton(onClick = { onOpenTask(openTask.id) }) { Text("Task open") }
        } else if (o.suggestedBy.isNotEmpty()) {
            androidx.compose.material3.Button(onClick = onPitch) { Text("Pitch") }
        } else {
            androidx.compose.material3.OutlinedButton(onClick = onPitch) { Text("Pitch") }
        }
    }
}

/** The Cross-sell list: every client's best pitches, or everyone without a chosen product */
private fun androidx.compose.foundation.lazy.LazyListScope.crossSellList(nav: NavHostController, query: String, onQuery: (String) -> Unit) {
    item { CrossSellList(nav, query, onQuery) }
}

@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
private fun CrossSellList(nav: NavHostController, query: String, onQuery: (String) -> Unit) {
    val app = LocalAppState.current
    val folders by app.folders.collectAsStateWithLifecycle()
    val policies by app.policies.collectAsStateWithLifecycle()
    val lapsed by app.lapsed.collectAsStateWithLifecycle()
    val tasks by app.allTasks.collectAsStateWithLifecycle()
    var product by rememberSaveable { mutableStateOf("") } // "" = best pitches for each client
    var limit by rememberSaveable { mutableStateOf(30) }
    val lapsedIds = remember(lapsed.items) { lapsed.items.map { it.id }.toSet() }
    val rows = remember(folders.items, policies.items, lapsed.items, tasks.items, product) {
        folders.items.mapNotNull { folder ->
            val members = policies.items.filter { it.id in folder.policyIds } + lapsed.items.filter { it.id in folder.policyIds }
            if (members.isEmpty()) return@mapNotNull null
            val profile = com.vedantinvest.app.domain.crossSellProfile(members, lapsedIds)
            val pitches = if (product.isNotEmpty()) profile.opportunities.filter { it.product == product }
            else profile.opportunities.filter { it.suggestedBy.isNotEmpty() || it.lapsed }.take(4)
            if (pitches.isEmpty()) null else Triple(folder, profile, pitches)
        }.sortedWith(
            compareByDescending<Triple<com.vedantinvest.app.data.ClientFolder, com.vedantinvest.app.domain.CrossSellProfile, List<com.vedantinvest.app.domain.CrossSellOpportunity>>> { it.third.first().suggestedBy.size }
                .thenByDescending { it.second.owned.size }
                .thenBy { it.first.name },
        )
    }
    val shown = rows.filter { query.isBlank() || it.first.name.contains(query.trim(), ignoreCase = true) }
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(
            "Products each client doesn't have with us yet. Pitch creates a task for it.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        SearchField(query, onQuery, "Search clients")
        com.vedantinvest.app.ui.components.ChoiceField(
            "Show",
            product,
            listOf("" to "Best pitches for each client") +
                com.vedantinvest.app.domain.CROSS_SELL_PRODUCTS.map { it to "Clients without ${com.vedantinvest.app.domain.displayProductType(it)}" },
            { product = it; limit = 30 },
        )
        Text("${shown.size} ${if (shown.size == 1) "client" else "clients"}", style = MaterialTheme.typography.bodySmall)
        if (folders.items.isEmpty()) Text("File policies into client folders first; their cross-sell ideas show here.")
        shown.take(limit).forEach { (folder, profile, pitches) ->
            val open = com.vedantinvest.app.domain.openCrossSellTasks(tasks.items, folder.id)
            SectionCard {
                TextButton(onClick = { nav.navigate(Routes.folder(folder.id)) }) { Text(folder.name, style = MaterialTheme.typography.titleMedium) }
                Text(
                    "Has: ${profile.owned.joinToString(", ", transform = { com.vedantinvest.app.domain.displayProductType(it) }).ifEmpty { "nothing active" }}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                pitches.forEach { o ->
                    PitchRow(o, open[o.product], { nav.navigate(Routes.newTask(folderId = folder.id, product = o.product)) }) { id -> nav.navigate(Routes.task(id)) }
                }
            }
        }
        if (shown.size > limit) TextButton(onClick = { limit += 30 }) { Text("Show more (${shown.size - limit} left)") }
    }
}
