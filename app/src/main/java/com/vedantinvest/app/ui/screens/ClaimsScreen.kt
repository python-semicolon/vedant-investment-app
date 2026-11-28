package com.vedantinvest.app.ui.screens

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.HealthAndSafety
import androidx.compose.material.icons.outlined.OpenInNew
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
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
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavHostController
import com.google.firebase.Timestamp
import com.vedantinvest.app.data.Files
import com.vedantinvest.app.data.Policy
import com.vedantinvest.app.data.PolicyRepository
import com.vedantinvest.app.data.toMap
import com.vedantinvest.app.domain.displayStoredDate
import com.vedantinvest.app.domain.iso
import com.vedantinvest.app.domain.matches
import com.vedantinvest.app.domain.today
import com.vedantinvest.app.ui.LocalAppState
import com.vedantinvest.app.ui.Routes
import com.vedantinvest.app.ui.components.Badge
import com.vedantinvest.app.ui.components.ConfirmDialog
import com.vedantinvest.app.ui.components.DateField
import com.vedantinvest.app.ui.components.DetailRow
import com.vedantinvest.app.ui.components.EmptyState
import com.vedantinvest.app.ui.components.Field
import com.vedantinvest.app.ui.components.Loading
import com.vedantinvest.app.ui.components.SearchField
import com.vedantinvest.app.ui.components.SectionCard
import com.vedantinvest.app.ui.components.Tone
import com.vedantinvest.app.ui.components.open
import com.vedantinvest.app.ui.components.rememberRunner

private const val CLAIMS_PAGE = 40

/** Claims on policies: in progress, settled (amount and date), last year's claim and documents */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
fun ClaimsScreen(nav: NavHostController, modifier: Modifier) {
    val app = LocalAppState.current
    val user by app.user.collectAsStateWithLifecycle()
    val state by app.policies.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val runner = rememberRunner()
    var tab by rememberSaveable { mutableStateOf("in-progress") }
    var query by rememberSaveable { mutableStateOf("") }
    var shown by rememberSaveable { mutableStateOf(CLAIMS_PAGE) }
    var settling by remember { mutableStateOf<Policy?>(null) }
    var starting by remember { mutableStateOf<Policy?>(null) }
    var removing by remember { mutableStateOf<Policy?>(null) }
    var lastYear by remember { mutableStateOf<Policy?>(null) }
    var uploadFor by remember { mutableStateOf<Policy?>(null) }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        val policy = uploadFor ?: return@rememberLauncherForActivityResult
        uploadFor = null
        if (uri == null) return@rememberLauncherForActivityResult
        val file = Files.describe(context, uri)
        runner.run("Claim document uploaded", "Failed to upload claim document") {
            val uploaded = Files.uploadClaimDocument(context, file, policy.id)
            val docs = policy.claimDocuments.map { it.toMap() } + mapOf(
                "fileName" to uploaded.fileName, "fileId" to uploaded.fileId, "downloadURL" to uploaded.downloadURL,
                "fileType" to uploaded.fileType, "fileSize" to uploaded.fileSize, "uploadedAt" to Timestamp.now(),
            )
            PolicyRepository.update(policy, mapOf("claimDocuments" to docs), user)
        }
    }

    val list = state.items.filter { p ->
        when (tab) {
            "in-progress" -> p.claimStatus == "in-progress"
            "settled" -> p.hasClaimSettled
            "last-year" -> p.hasClaimLastYear
            else -> true
        } && p.matches(query)
    }

    LazyColumn(modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item { SearchField(query, { query = it; shown = CLAIMS_PAGE }, "Search policies") }
        item {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(
                    "in-progress" to "In progress ${state.items.count { it.claimStatus == "in-progress" }}",
                    "settled" to "Settled ${state.items.count { it.hasClaimSettled }}",
                    "last-year" to "Claim last year",
                    "all" to "All policies",
                ).forEach { (key, label) -> FilterChip(selected = tab == key, onClick = { tab = key; shown = CLAIMS_PAGE }, label = { Text(label) }) }
            }
        }
        when {
            state.loading -> item { Loading() }
            list.isEmpty() -> item {
                EmptyState(
                    "No claims here",
                    if (tab == "all") "No policies match the search." else "Start a claim from a policy under All policies.",
                    Icons.Outlined.HealthAndSafety,
                )
            }
            else -> items(list.take(shown), key = { it.id }) { policy ->
                SectionCard {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            TextButton(onClick = { nav.navigate(Routes.policy(policy.id)) }) {
                                Text(policy.policyholderName, style = MaterialTheme.typography.titleMedium)
                            }
                            Text(
                                listOf(policy.policyNumber, policy.insuranceCompany, policy.registrationNo).filter { it.isNotBlank() }.joinToString(" · "),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        when {
                            policy.hasClaimSettled -> Badge("Settled", Tone.Success)
                            policy.claimStatus == "in-progress" -> Badge("In progress", Tone.Warning)
                        }
                    }
                    if (policy.hasClaimSettled) {
                        DetailRow("Settled amount", policy.settledAmount.takeIf { it.isNotBlank() }?.let { "₹$it" })
                        DetailRow("Settled on", displayStoredDate(policy.settlementDate))
                    }
                    if (policy.hasClaimLastYear) {
                        DetailRow("Last year's claim", listOf(
                            policy.lastClaimDate.takeIf { it.isNotBlank() }?.let(::displayStoredDate),
                            policy.lastClaimAmount.takeIf { it.isNotBlank() }?.let { "₹$it" },
                        ).filterNotNull().joinToString(" · ").ifBlank { "Yes" })
                    }
                    DetailRow("NCB", policy.ncbPercentage.takeIf { it.isNotBlank() }?.let { "$it%" })
                    policy.claimDocuments.forEach { doc ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(doc.fileName, modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                            IconButton(onClick = { context.open(doc.downloadURL) }) { Icon(Icons.Outlined.OpenInNew, "Open ${doc.fileName}") }
                            IconButton(onClick = {
                                runner.run("Claim document deleted") {
                                    Files.delete(doc.fileId)
                                    PolicyRepository.update(policy, mapOf("claimDocuments" to policy.claimDocuments.filter { it.fileId != doc.fileId }.map { it.toMap() }), user)
                                }
                            }) { Icon(Icons.Outlined.Delete, "Delete ${doc.fileName}") }
                        }
                    }
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        when {
                            policy.hasClaimSettled -> Unit
                            policy.claimStatus == "in-progress" -> OutlinedButton(onClick = { settling = policy }) { Text("Settle claim") }
                            else -> OutlinedButton(onClick = { starting = policy }) { Text("Start claim") }
                        }
                        OutlinedButton(onClick = { uploadFor = policy; picker.launch(arrayOf("*/*")) }) { Text("Upload document") }
                        TextButton(onClick = { lastYear = policy }) { Text(if (policy.hasClaimLastYear) "Last year's claim" else "Claim last year?") }
                        if (policy.claimStatus != "none" || policy.hasClaimSettled || policy.claimDocuments.isNotEmpty() || policy.hasClaimLastYear) {
                            TextButton(onClick = { removing = policy }) { Text("Remove claim") }
                        }
                    }
                }
            }
        }
        if (list.size > shown) item { TextButton(onClick = { shown += CLAIMS_PAGE }) { Text("Show more") } }
    }

    starting?.let { policy ->
        AlertDialog(
            onDismissRequest = { starting = null },
            title = { Text("Claim for ${policy.policyholderName}") },
            text = { Text("Mark the claim in progress, or record it settled now. Settling with NCB 0 also sets the no-claim bonus to 0.") },
            confirmButton = {
                Column(horizontalAlignment = Alignment.End) {
                    TextButton(onClick = {
                        starting = null
                        runner.run("Claim marked as in progress") { PolicyRepository.update(policy, mapOf("claimStatus" to "in-progress"), user) }
                    }) { Text("In progress") }
                    TextButton(onClick = { starting = null; settling = policy }) { Text("Settled") }
                    TextButton(onClick = {
                        starting = null
                        runner.run("NCB set to 0. Now enter the settlement.", onDone = { settling = policy }) {
                            PolicyRepository.update(policy, mapOf("ncbPercentage" to "0"), user)
                        }
                    }) { Text("Settled, NCB 0") }
                }
            },
            dismissButton = { TextButton(onClick = { starting = null }) { Text("Cancel") } },
        )
    }
    settling?.let { policy ->
        var amount by rememberSaveable { mutableStateOf("") }
        var date by rememberSaveable { mutableStateOf(today().iso()) }
        AlertDialog(
            onDismissRequest = { settling = null },
            title = { Text("Settle claim") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Field("Settled amount (₹)", amount, { amount = it.filter { c -> c.isDigit() || c == '.' } }, keyboardType = KeyboardType.Decimal)
                    DateField("Settlement date", date, { date = it }, clearable = false)
                }
            },
            confirmButton = {
                TextButton(enabled = (amount.toDoubleOrNull() ?: 0.0) > 0 && date.isNotBlank(), onClick = {
                    settling = null
                    runner.run("Claim settled") {
                        PolicyRepository.update(policy, mapOf("hasClaimSettled" to true, "claimStatus" to "settled", "settledAmount" to amount, "settlementDate" to date), user)
                    }
                }) { Text("Save") }
            },
            dismissButton = { TextButton(onClick = { settling = null }) { Text("Cancel") } },
        )
    }
    lastYear?.let { policy ->
        var has by rememberSaveable { mutableStateOf(true) }
        var date by rememberSaveable { mutableStateOf(policy.lastClaimDate) }
        var amount by rememberSaveable { mutableStateOf(policy.lastClaimAmount) }
        AlertDialog(
            onDismissRequest = { lastYear = null },
            title = { Text("Claim last year") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    ToggleRow("There was a claim last year", has) { has = it }
                    if (has) {
                        DateField("Claim date", date, { date = it })
                        Field("Claim amount (₹)", amount, { amount = it }, keyboardType = KeyboardType.Decimal)
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    lastYear = null
                    runner.run("Last year's claim saved") {
                        PolicyRepository.update(
                            policy,
                            mapOf("hasClaimLastYear" to has, "lastClaimDate" to if (has) date else "", "lastClaimAmount" to if (has) amount else ""),
                            user,
                        )
                    }
                }) { Text("Save") }
            },
            dismissButton = { TextButton(onClick = { lastYear = null }) { Text("Cancel") } },
        )
    }
    removing?.let { policy ->
        ConfirmDialog(
            "Remove the claim?", "Clears the claim status, settlement, last year's claim and deletes the claim documents for ${policy.policyholderName}.", "Remove",
            destructive = true,
            onDismiss = { removing = null },
            onConfirm = {
                removing = null
                runner.run("Claim removed for this policy") {
                    policy.claimDocuments.forEach { Files.delete(it.fileId) }
                    PolicyRepository.update(
                        policy,
                        mapOf(
                            "claimStatus" to "none", "hasClaimSettled" to false, "settledAmount" to "", "settlementDate" to "",
                            "lastClaimAmount" to "", "lastClaimDate" to "", "hasClaimLastYear" to false, "claimDocuments" to emptyList<Any>(),
                        ),
                        user,
                    )
                }
            },
        )
    }
}

