package com.vedantinvest.app.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AddTask
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.OpenInNew
import androidx.compose.material.icons.outlined.Repeat
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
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
import com.vedantinvest.app.data.ClientFolder
import com.vedantinvest.app.data.FolderRepository
import com.vedantinvest.app.data.FolderTarget
import com.vedantinvest.app.data.Policy
import com.vedantinvest.app.data.PolicyRepository
import com.vedantinvest.app.data.StoredDocument
import com.vedantinvest.app.domain.commissionEntry
import com.vedantinvest.app.domain.displayStoredDate
import com.vedantinvest.app.domain.lineOfBusiness
import com.vedantinvest.app.domain.premium
import com.vedantinvest.app.domain.renewalMessage
import com.vedantinvest.app.domain.rupees
import com.vedantinvest.app.domain.rupeesExact
import com.vedantinvest.app.ui.LocalAppState
import com.vedantinvest.app.ui.Routes
import com.vedantinvest.app.ui.SubScreen
import com.vedantinvest.app.ui.components.Badge
import com.vedantinvest.app.ui.components.ConfirmDialog
import com.vedantinvest.app.ui.components.ContactButtons
import com.vedantinvest.app.ui.components.DetailRow
import com.vedantinvest.app.ui.components.EmptyState
import com.vedantinvest.app.ui.components.Field
import com.vedantinvest.app.ui.components.Loading
import com.vedantinvest.app.ui.components.SectionCard
import com.vedantinvest.app.ui.components.Tone
import com.vedantinvest.app.ui.components.open
import com.vedantinvest.app.ui.components.rememberRunner

@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
fun PolicyDetailScreen(id: String, nav: NavHostController, modifier: Modifier) {
    val app = LocalAppState.current
    val user by app.user.collectAsStateWithLifecycle()
    val policies by app.policies.collectAsStateWithLifecycle()
    val folders by app.folders.collectAsStateWithLifecycle()
    val policy = policies.items.firstOrNull { it.id == id }
    val runner = rememberRunner()
    var menu by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }
    var editingNotes by remember { mutableStateOf(false) }
    var choosingFolder by remember { mutableStateOf(false) }
    val context = LocalContext.current

    SubScreen(
        title = policy?.policyholderName?.ifBlank { "Policy" } ?: "Policy",
        onBack = { nav.popBackStack() },
        modifier = modifier,
        actions = {
            if (policy != null) {
                IconButton(onClick = { nav.navigate(Routes.editPolicy(policy.id)) }) { Icon(Icons.Outlined.Edit, "Edit policy") }
                IconButton(onClick = { menu = true }) { Icon(Icons.Outlined.MoreVert, "More actions") }
                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                    DropdownMenuItem(text = { Text("Renew policy") }, leadingIcon = { Icon(Icons.Outlined.Repeat, null) }, onClick = {
                        menu = false
                        nav.navigate(Routes.renewPolicy(policy.id))
                    })
                    DropdownMenuItem(text = { Text("Add a task") }, leadingIcon = { Icon(Icons.Outlined.AddTask, null) }, onClick = {
                        menu = false
                        nav.navigate(Routes.newTask(policyId = policy.id))
                    })
                    DropdownMenuItem(text = { Text("Client folder") }, leadingIcon = { Icon(Icons.Outlined.Folder, null) }, onClick = {
                        menu = false
                        choosingFolder = true
                    })
                    DropdownMenuItem(text = { Text("Delete") }, leadingIcon = { Icon(Icons.Outlined.Delete, null) }, onClick = {
                        menu = false
                        confirmDelete = true
                    })
                }
            }
        },
    ) { padding ->
        when {
            policy == null && policies.loading -> Loading(Modifier.padding(padding))
            policy == null -> EmptyState("Policy not found", "It may have been deleted, lapsed or moved.", modifier = Modifier.padding(padding))
            else -> {
                val folder = folders.items.firstOrNull { policy.id in it.policyIds }
                LazyColumn(Modifier.fillMaxSize().padding(padding), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    item {
                        SectionCard {
                            Text(policy.policyholderName.ifBlank { "Unnamed" }, style = MaterialTheme.typography.titleLarge)
                            Text(
                                listOf(com.vedantinvest.app.domain.displayProductType(policy.productType), policy.insuranceCompany).filter { it.isNotBlank() }.joinToString(" · "),
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                ExpiryBadge(policy)
                                if (policy.businessType.isNotBlank()) Badge(policy.businessType, Tone.Info)
                                if (policy.isOthersPolicy) Badge("Others policy", Tone.Neutral)
                                if (policy.isOneTimePolicy) Badge("One-time", Tone.Neutral)
                                if (policy.claimStatus == "in-progress") Badge("Claim in progress", Tone.Warning)
                                if (policy.hasClaimSettled) Badge("Claim settled", Tone.Success)
                            }
                            ContactButtons(policy.contactNo, policy.emailId, renewalMessage(policy.policyholderName, policy), "Your insurance renewal")
                        }
                    }
                    // What can be done with the policy, in plain buttons
                    item {
                        SectionCard(title = "What do you want to do?") {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                ActionButton("Edit", Icons.Outlined.Edit, Modifier.weight(1f)) { nav.navigate(Routes.editPolicy(policy.id)) }
                                ActionButton("Renew", Icons.Outlined.Repeat, Modifier.weight(1f)) { nav.navigate(Routes.renewPolicy(policy.id)) }
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                ActionButton("Add task", Icons.Outlined.AddTask, Modifier.weight(1f)) { nav.navigate(Routes.newTask(policyId = policy.id)) }
                                ActionButton("Client folder", Icons.Outlined.Folder, Modifier.weight(1f)) { choosingFolder = true }
                            }
                            if (policy.documentUrl.isNotBlank()) {
                                ActionButton("Open policy PDF", Icons.Outlined.OpenInNew, Modifier.fillMaxWidth()) { context.open(policy.documentUrl) }
                            }
                        }
                    }
                    item {
                        SectionCard(title = "Policy") {
                            DetailRow("Policy number", policy.policyNumber)
                            DetailRow("Line of business", policy.lineOfBusiness())
                            DetailRow("Start date", displayStoredDate(policy.startDate))
                            DetailRow("Expiry date", displayStoredDate(policy.expiryDate))
                            DetailRow("Business type", policy.businessType)
                            DetailRow("Lead source", policy.leadSource)
                            DetailRow("Reference", policy.referenceFromName)
                            DetailRow("Entry by", policy.entryBy)
                            DetailRow("Checked by", policy.checkedBy)
                            DetailRow("Remark", policy.remark)
                            DetailRow("Client folder", folder?.name ?: "Not in a folder")
                        }
                    }
                    item {
                        SectionCard(title = "Premium") {
                            DetailRow("Net premium", policy.netPremium.takeIf { it.isNotBlank() }?.let { "₹$it" })
                            DetailRow("GST", policy.gst.takeIf { it.isNotBlank() }?.let { "₹$it" })
                            DetailRow("Total premium", rupees(policy.premium()))
                            DetailRow("IDV", policy.idv)
                            DetailRow("NCB", policy.ncbPercentage.takeIf { it.isNotBlank() }?.let { "$it%" })
                            if (user?.isAdmin == true) {
                                val entry = commissionEntry(policy)
                                DetailRow(
                                    "Commission",
                                    when {
                                        entry.commission > 0 -> rupeesExact(entry.commission) + (entry.percent?.let { " ($it%)" } ?: "")
                                        policy.commissionPercent.isNotBlank() -> "${policy.commissionPercent}% (net premium missing)"
                                        else -> "Not entered"
                                    },
                                )
                            }
                        }
                    }
                    if (listOf(policy.registrationNo, policy.engineNo, policy.chasisNo, policy.hp).any { it.isNotBlank() }) {
                        item {
                            SectionCard(title = "Vehicle") {
                                DetailRow("Registration no.", policy.registrationNo)
                                DetailRow("Engine no.", policy.engineNo)
                                DetailRow("Chassis no.", policy.chasisNo)
                                DetailRow("HP / CC", policy.hp)
                            }
                        }
                    }
                    item {
                        SectionCard(title = "Contact") {
                            DetailRow("Phone", policy.contactNo.ifBlank { "Not set" })
                            DetailRow("Email", policy.emailId.ifBlank { "Not set" })
                            DetailRow("Address", policy.riskLocationAddress)
                        }
                    }
                    item {
                        SectionCard(title = "Documents") {
                            if (policy.documentUrl.isNotBlank()) {
                                OutlinedButton(onClick = { context.open(policy.documentUrl) }, modifier = Modifier.fillMaxWidth()) {
                                    Icon(Icons.Outlined.OpenInNew, null)
                                    Text("  Open policy document")
                                }
                            }
                            if (policy.documentsFolderLink.isNotBlank()) {
                                OutlinedButton(onClick = { context.open(policy.documentsFolderLink) }, modifier = Modifier.fillMaxWidth()) {
                                    Icon(Icons.Outlined.Folder, null)
                                    Text("  Open documents folder")
                                }
                            }
                            (policy.folderFiles + policy.claimDocuments).forEach { doc -> DocumentRow(doc) }
                            if (policy.documentUrl.isBlank() && policy.documentsFolderLink.isBlank() && policy.folderFiles.isEmpty() && policy.claimDocuments.isEmpty()) {
                                Text("No documents uploaded", color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                    item {
                        SectionCard(title = "Notes", action = { TextButton(onClick = { editingNotes = true }) { Text(if (policy.notes.isBlank()) "Add" else "Edit") } }) {
                            Text(policy.notes.ifBlank { "No notes" }, color = if (policy.notes.isBlank()) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface)
                        }
                    }
                }

                if (confirmDelete) {
                    ConfirmDialog(
                        title = "Delete this policy?",
                        message = "${policy.policyholderName}'s policy moves to Restore, where it can be brought back.",
                        confirmLabel = "Delete",
                        destructive = true,
                        onDismiss = { confirmDelete = false },
                        onConfirm = {
                            confirmDelete = false
                            runner.run("Policy deleted", onDone = { nav.popBackStack() }) { PolicyRepository.delete(policy.id, user) }
                        },
                    )
                }
                if (editingNotes) {
                    NotesDialog(policy.notes, onDismiss = { editingNotes = false }) { notes ->
                        editingNotes = false
                        runner.run("Notes saved") { PolicyRepository.update(policy, mapOf("notes" to notes), user) }
                    }
                }
                if (choosingFolder) {
                    FolderPickerDialog(
                        folders = folders.items,
                        current = folder,
                        onDismiss = { choosingFolder = false },
                    ) { target ->
                        choosingFolder = false
                        runner.run("Client folder updated") {
                            if (target == null) folder?.let { FolderRepository.removePolicy(it, policy.id) }
                            else FolderRepository.fileInFolder(target, listOf(policy.id), folders.items, user)
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun DocumentRow(doc: StoredDocument) {
    val context = LocalContext.current
    ListItem(
        headlineContent = { Text(doc.fileName.ifBlank { "Document" }) },
        supportingContent = { Text(doc.fileType.substringAfterLast('/').uppercase()) },
        trailingContent = { IconButton(onClick = { context.open(doc.downloadURL) }) { Icon(Icons.Outlined.OpenInNew, "Open ${doc.fileName}") } },
        modifier = Modifier.fillMaxWidth(),
    )
}

@Composable
fun NotesDialog(initial: String, onDismiss: () -> Unit, onSave: (String) -> Unit) {
    var text by rememberSaveable { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Notes") },
        text = { Field("Notes", text, { text = it }, singleLine = false, minLines = 4) },
        confirmButton = { TextButton(onClick = { onSave(text.trim()) }) { Text("Save") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

/** Pick a client folder for a policy: an existing one, a new one, or none (null) */
@Composable
fun FolderPickerDialog(folders: List<ClientFolder>, current: ClientFolder?, onDismiss: () -> Unit, onPick: (FolderTarget?) -> Unit) {
    var choice by remember { mutableStateOf(current?.id ?: "") }
    var newName by rememberSaveable { mutableStateOf("") }
    var filter by rememberSaveable { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Client folder") },
        text = {
            Column(Modifier.heightIn(max = 460.dp).verticalScroll(rememberScrollState())) {
                Field("Search folders", filter, { filter = it })
                PickRow("No folder", choice == "") { choice = "" }
                PickRow("New folder", choice == "new") { choice = "new" }
                if (choice == "new") Field("New folder name", newName, { newName = it })
                HorizontalDivider()
                folders.filter { filter.isBlank() || it.name.contains(filter, ignoreCase = true) }.forEach { folder ->
                    PickRow(folder.name, choice == folder.id) { choice = folder.id }
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = choice != "new" || newName.isNotBlank(),
                onClick = {
                    onPick(
                        when (choice) {
                            "" -> null
                            "new" -> FolderTarget.New(newName)
                            else -> FolderTarget.Existing(choice)
                        },
                    )
                },
            ) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

@Composable
fun PickRow(label: String, selected: Boolean, onClick: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
        RadioButton(selected = selected, onClick = onClick)
        TextButton(onClick = onClick, modifier = Modifier.weight(1f)) {
            Text(label, color = MaterialTheme.colorScheme.onSurface, modifier = Modifier.fillMaxWidth())
        }
    }
}

/** A big labelled button for a policy action */
@Composable
fun ActionButton(label: String, icon: androidx.compose.ui.graphics.vector.ImageVector, modifier: Modifier = Modifier, onClick: () -> Unit) {
    OutlinedButton(onClick = onClick, modifier = modifier.heightIn(min = 52.dp)) {
        Icon(icon, null, Modifier.size(20.dp))
        Text("  $label", maxLines = 1)
    }
}
