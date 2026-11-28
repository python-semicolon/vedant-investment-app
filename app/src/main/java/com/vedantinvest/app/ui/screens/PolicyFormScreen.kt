package com.vedantinvest.app.ui.screens

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AttachFile
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.vedantinvest.app.data.FolderRepository
import com.vedantinvest.app.data.FolderTarget
import com.vedantinvest.app.data.Files
import com.vedantinvest.app.data.LeadRepository
import com.vedantinvest.app.data.PickedFile
import com.vedantinvest.app.data.Policy
import com.vedantinvest.app.data.PolicyRepository
import com.vedantinvest.app.domain.PRODUCT_TYPES
import com.vedantinvest.app.domain.commissionFor
import com.vedantinvest.app.domain.iso
import com.vedantinvest.app.domain.leadSourceOptions
import com.vedantinvest.app.domain.nextTermDates
import com.vedantinvest.app.domain.normalizeKey
import com.vedantinvest.app.domain.rupeesExact
import com.vedantinvest.app.domain.today
import com.vedantinvest.app.ui.LocalAppState
import com.vedantinvest.app.ui.SubScreen
import com.vedantinvest.app.ui.components.ChoiceField
import com.vedantinvest.app.ui.components.DateField
import com.vedantinvest.app.ui.components.EmptyState
import com.vedantinvest.app.ui.components.ErrorText
import com.vedantinvest.app.ui.components.Field
import com.vedantinvest.app.ui.components.LocalSnackbar
import com.vedantinvest.app.ui.components.SectionCard
import com.vedantinvest.app.ui.components.simpleOptions
import kotlinx.coroutines.launch
import java.net.URI

// The text fields of a policy, as the website keeps them
private val TEXT_FIELDS = listOf(
    "policyholderName", "productType", "contactNo", "emailId", "insuranceCompany", "policyNumber", "startDate", "expiryDate",
    "registrationNo", "engineNo", "chasisNo", "hp", "riskLocationAddress", "idv", "netPremium", "gst", "totalPremium",
    "commissionPercent", "commissionAmount", "remark", "referenceFromName", "ncbPercentage", "leadSource", "entryBy", "checkedBy",
    "pdfLink", "pdfFileName", "fileId", "documentsFolderLink", "notes",
)

private fun hostOf(url: String) = runCatching { URI(url.trim()).host.orEmpty() }.getOrDefault("")

/**
 * Add Policy, Edit Policy and Renew Policy in one form. A renewal starts from last year's term
 * (client, vehicle and contact carry over; dates move a year) and saving it marks that term
 * renewed. Opened from a won lead, the lead's details fill in and the lead records the policy.
 */
@Composable
fun PolicyFormScreen(
    editId: String?,
    renewId: String?,
    leadId: String?,
    onDone: (String) -> Unit,
    onBack: () -> Unit,
    inMenu: Boolean,
    modifier: Modifier,
) {
    val app = LocalAppState.current
    val user by app.user.collectAsStateWithLifecycle()
    val policies by app.policies.collectAsStateWithLifecycle()
    val folders by app.folders.collectAsStateWithLifecycle()
    val leads by app.leads.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val snackbar = LocalSnackbar.current
    val scope = rememberCoroutineScope()

    val editing: Policy? = editId?.let { id -> policies.items.firstOrNull { it.id == id } }
    val previousTerm: Policy? = renewId?.let { id -> policies.items.firstOrNull { it.id == id } }
    val wonLead = leadId?.let { id -> leads.items.firstOrNull { it.id == id } }

    // Kept across screen rotation, like the other fields
    val values = rememberSaveable(
        saver = listSaver(
            save = { map -> map.flatMap { listOf(it.key, it.value) } },
            restore = { list -> mutableStateMapOf<String, String>().apply { list.chunked(2).forEach { (k, v) -> put(k, v) } } },
        ),
    ) { mutableStateMapOf<String, String>() }
    var oneTime by rememberSaveable { mutableStateOf(false) }
    var othersPolicy by rememberSaveable { mutableStateOf(false) }
    var commissionAsAmount by rememberSaveable { mutableStateOf(false) }
    var folderMode by rememberSaveable { mutableStateOf("none") } // none | existing | new
    var folderId by rememberSaveable { mutableStateOf("") }
    var folderName by rememberSaveable { mutableStateOf("") }
    var folderTouched by rememberSaveable { mutableStateOf(false) }
    var pickedPdf by remember { mutableStateOf<PickedFile?>(null) }
    var errors by remember { mutableStateOf(mapOf<String, String>()) }
    var saving by remember { mutableStateOf(false) }
    var initialised by rememberSaveable { mutableStateOf(false) }

    fun v(field: String) = values[field].orEmpty()
    fun set(field: String, value: String) {
        values[field] = value
        if (errors.containsKey(field)) errors = errors - field
    }

    // Fill the form once the policy, renewal or lead it starts from has loaded
    LaunchedEffect(editing?.id, previousTerm?.id, wonLead?.id) {
        if (initialised) return@LaunchedEffect
        when {
            editId != null -> editing?.let { p ->
                TEXT_FIELDS.forEach { values[it] = p.text(it) }
                oneTime = p.isOneTimePolicy
                othersPolicy = p.isOthersPolicy
                commissionAsAmount = p.commissionAmount.isNotBlank()
                initialised = true
            }
            renewId != null -> previousTerm?.let { p ->
                // NCB, IDV and remarks change yearly, so they aren't copied
                listOf("policyholderName", "insuranceCompany", "contactNo", "emailId", "registrationNo", "engineNo", "chasisNo", "hp",
                    "riskLocationAddress", "referenceFromName", "leadSource", "documentsFolderLink", "commissionPercent", "productType")
                    .forEach { values[it] = p.text(it) }
                val (start, expiry) = nextTermDates(p.expiryDate)
                values["startDate"] = start
                values["expiryDate"] = expiry
                othersPolicy = p.isOthersPolicy
                values["entryBy"] = user?.displayName.orEmpty()
                initialised = true
            }
            leadId != null -> wonLead?.let { lead ->
                values["policyholderName"] = lead.name.trim()
                values["contactNo"] = lead.phone.orEmpty()
                values["emailId"] = lead.email.orEmpty()
                values["leadSource"] = lead.leadSource.orEmpty()
                values["productType"] = lead.interestedIn.orEmpty()
                values["entryBy"] = user?.displayName.orEmpty()
                initialised = true
            }
            else -> {
                values["entryBy"] = user?.displayName.orEmpty()
                initialised = true
            }
        }
    }

    // New policies: suggest the client's folder (last year's for a renewal, else one whose
    // policies are in the same name) until a folder is picked by hand
    val isNew = editId == null
    LaunchedEffect(folders.items, v("policyholderName"), previousTerm?.id) {
        if (!isNew || folderTouched) return@LaunchedEffect
        val renewalFolder = previousTerm?.let { p -> folders.items.firstOrNull { p.id in it.policyIds } }
        val key = normalizeKey(v("policyholderName"))
        val matches = renewalFolder?.let { listOf(it) } ?: if (key.isEmpty()) emptyList() else folders.items.filter { folder ->
            normalizeKey(folder.name) == key || policies.items.any { it.id in folder.policyIds && normalizeKey(it.policyholderName) == key }
        }
        if (matches.size == 1) {
            folderMode = "existing"
            folderId = matches.first().id
        } else {
            folderMode = "none"
        }
    }

    val pdfPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri != null) pickedPdf = Files.describe(context, uri)
    }

    val title = when {
        editId != null -> "Edit policy"
        renewId != null -> "Renew policy"
        else -> "Add policy"
    }

    fun validate(): Boolean {
        val e = mutableMapOf<String, String>()
        if (v("policyholderName").isBlank()) e["policyholderName"] = "Policyholder name is required"
        if (v("productType").isBlank()) e["productType"] = "Product type is required"
        v("pdfLink").takeIf { it.isNotBlank() }?.let { link ->
            val host = hostOf(link)
            if (host.isEmpty()) e["pdfLink"] = "Please provide a valid URL."
            else if (!host.contains("firebasestorage.googleapis.com") && !host.contains("drive.google.com")) {
                e["pdfLink"] = "Please provide a valid Google Drive or Firebase Storage link."
            }
        }
        v("documentsFolderLink").takeIf { it.isNotBlank() }?.let { link ->
            val host = hostOf(link)
            if (host.isEmpty()) e["documentsFolderLink"] = "Please provide a valid URL."
            else if (!host.contains("drive.google.com")) e["documentsFolderLink"] = "Please provide a valid Google Drive folder link."
        }
        if (isNew) {
            if (folderMode == "existing" && folders.items.none { it.id == folderId }) e["folder"] = "Choose the client folder, or pick \"No folder\""
            if (folderMode == "new" && folderName.isBlank()) e["folder"] = "Enter a name for the new client folder"
        }
        val number = v("policyNumber").trim()
        if (number.isNotEmpty()) {
            val duplicate = policies.items.any {
                it.policyNumber.equals(number, ignoreCase = true) && it.id != editId && it.id != previousTerm?.id
            }
            if (duplicate) e["policyNumber"] = "This policy number already exists. Please enter a unique policy number."
        }
        errors = e
        return e.isEmpty()
    }

    fun save() {
        if (saving || !validate()) {
            if (errors.isNotEmpty()) scope.launch { snackbar.showSnackbar("Please fix the errors in the form") }
            return
        }
        saving = true
        scope.launch {
            try {
                // A value on the chosen commission tab replaces the other one
                val percent = if (commissionAsAmount && v("commissionAmount").isNotBlank()) "" else v("commissionPercent")
                val amount = if (!commissionAsAmount && v("commissionPercent").isNotBlank()) "" else v("commissionAmount")
                if (pickedPdf != null) {
                    val uploaded = Files.uploadPolicyDocument(context, pickedPdf!!, editId)
                    values["pdfLink"] = uploaded.downloadURL
                    values["pdfFileName"] = uploaded.fileName
                    values["fileId"] = uploaded.fileId
                    pickedPdf = null
                }
                if (editing != null) {
                    val form = TEXT_FIELDS.associateWith { v(it).let { value -> if (it == "policyholderName") value.trim() else value } } +
                        mapOf("commissionPercent" to percent, "commissionAmount" to amount)
                    val changes: MutableMap<String, Any?> = form.filter { (field, value) -> value != editing.text(field) }.toMutableMap()
                    if (oneTime != editing.isOneTimePolicy) changes["isOneTimePolicy"] = oneTime
                    if (othersPolicy != editing.isOthersPolicy) changes["isOthersPolicy"] = othersPolicy
                    if ("totalPremium" in changes) changes["premiumAmount"] = v("totalPremium").replace(",", "").toDoubleOrNull() ?: 0.0
                    if (changes.isNotEmpty()) PolicyRepository.update(editing, changes, user)
                    snackbar.showSnackbar(if (changes.isEmpty()) "No changes to save" else "Policy updated")
                    onDone(editing.id)
                    return@launch
                }

                val today = today()
                val data = mutableMapOf<String, Any?>(
                    "policyholderName" to v("policyholderName").trim(),
                    "policyType" to "General",
                    "insuranceCompany" to v("insuranceCompany").ifBlank { "General Insurance Company" },
                    "policyNumber" to v("policyNumber").trim().ifBlank { "GEN-${System.currentTimeMillis()}" },
                    "businessType" to if (previousTerm != null) "Renewal" else "New",
                    "entryBy" to v("entryBy"),
                    "checkedBy" to v("checkedBy"),
                    "leadSource" to v("leadSource").trim(),
                    "startDate" to v("startDate").ifBlank { today.iso() },
                    "expiryDate" to v("expiryDate").ifBlank { today.plusYears(1).iso() },
                    "premiumAmount" to (v("totalPremium").replace(",", "").toDoubleOrNull() ?: 0.0),
                    "commissionPercent" to percent,
                    "commissionAmount" to amount,
                    "productType" to v("productType"),
                    "isOneTimePolicy" to oneTime,
                    "isOthersPolicy" to othersPolicy,
                    // The newest term needs its own reminder; isRenewed is set when it is renewed later
                    "isRenewed" to false,
                    "renewedFromPolicyId" to previousTerm?.id,
                    "fromLeadId" to wonLead?.id,
                )
                listOf("contactNo", "emailId", "registrationNo", "engineNo", "chasisNo", "hp", "riskLocationAddress", "idv", "netPremium",
                    "gst", "totalPremium", "remark", "referenceFromName", "ncbPercentage", "pdfLink", "pdfFileName", "fileId",
                    "documentsFolderLink", "notes").forEach { data[it] = v(it) }
                val newId = PolicyRepository.add(data, user)

                val problems = mutableListOf<String>()
                if (wonLead != null && user != null) {
                    runCatching { LeadRepository.markConverted(wonLead, newId, user!!) }
                        .onFailure { problems += "${wonLead.name}'s lead could not be updated" }
                }
                if (previousTerm != null) {
                    // Last year's term stays on record, marked renewed for this term only
                    runCatching {
                        PolicyRepository.update(previousTerm, mapOf("isRenewed" to true, "renewedForExpiry" to previousTerm.expiryDate), user)
                    }.onFailure { problems += "last year's term could not be marked renewed" }
                }
                runCatching {
                    when (folderMode) {
                        "existing" -> FolderRepository.addNewPolicy(FolderTarget.Existing(folderId), newId, user)
                        "new" -> FolderRepository.addNewPolicy(FolderTarget.New(folderName), newId, user)
                    }
                }.onFailure { problems += "it could not be added to the client folder" }
                snackbar.showSnackbar(
                    if (problems.isEmpty()) "Policy added" else "Policy saved, but ${problems.joinToString(" and ")}.",
                )
                onDone(newId)
            } catch (e: Exception) {
                snackbar.showSnackbar("Couldn't save the policy. Please try again.")
            } finally {
                saving = false
            }
        }
    }

    val body: @Composable (Modifier) -> Unit = { m ->
        if (editId != null && editing == null) {
            EmptyState("Policy not found", "It may have been deleted or moved.", modifier = m)
        } else {
            Column(
                m.fillMaxSize().imePadding().verticalScroll(rememberScrollState()).padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                if (previousTerm != null) {
                    Text("Renewing ${previousTerm.policyholderName}'s policy ${previousTerm.policyNumber}. Saving marks last year's term renewed.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                if (wonLead != null) {
                    Text("Adding the policy for won lead ${wonLead.name}.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                if (errors.isNotEmpty()) ErrorText("Please fix the highlighted fields.")

                if (isNew) {
                    SectionCard(title = "Client folder") {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            listOf("none" to "No folder", "existing" to "Existing", "new" to "New folder").forEach { (mode, label) ->
                                FilterChip(selected = folderMode == mode, onClick = { folderMode = mode; folderTouched = true; errors = errors - "folder" }, label = { Text(label) })
                            }
                        }
                        when (folderMode) {
                            "existing" -> ChoiceField(
                                "Folder", folderId, folders.items.map { it.id to it.name },
                                { folderId = it; folderTouched = true; errors = errors - "folder" }, error = errors["folder"],
                            )
                            "new" -> Field("New folder name", folderName, { folderName = it; folderTouched = true; errors = errors - "folder" }, error = errors["folder"])
                        }
                    }
                }

                SectionCard(title = "Client") {
                    Field("Policyholder name *", v("policyholderName"), { set("policyholderName", it) }, error = errors["policyholderName"])
                    ChoiceField("Product type *", v("productType"), simpleOptions(PRODUCT_TYPES), { set("productType", it) }, allowCustom = true, error = errors["productType"])
                    Field("Contact number", v("contactNo"), { set("contactNo", it) }, keyboardType = KeyboardType.Phone)
                    Field("Email", v("emailId"), { set("emailId", it) }, keyboardType = KeyboardType.Email)
                    ChoiceField("Lead source", v("leadSource"), simpleOptions(leadSourceOptions(policies.items.map { it.leadSource })), { set("leadSource", it) }, allowCustom = true)
                    Field("Reference from", v("referenceFromName"), { set("referenceFromName", it) })
                }

                SectionCard(title = "Policy") {
                    Field("Insurance company", v("insuranceCompany"), { set("insuranceCompany", it) })
                    Field("Policy number", v("policyNumber"), { set("policyNumber", it) }, error = errors["policyNumber"])
                    DateField("Start date", v("startDate"), { set("startDate", it) })
                    DateField("Expiry date", v("expiryDate"), { set("expiryDate", it) })
                    ToggleRow("One-time policy (no renewal reminders)", oneTime) { oneTime = it }
                    ToggleRow("Others policy (left out of business stats)", othersPolicy) { othersPolicy = it }
                }

                SectionCard(title = "Vehicle / risk") {
                    Field("Registration no.", v("registrationNo"), { set("registrationNo", it.uppercase()) })
                    Field("Engine no.", v("engineNo"), { set("engineNo", it) })
                    Field("Chassis no.", v("chasisNo"), { set("chasisNo", it) })
                    Field("HP / CC", v("hp"), { set("hp", it) })
                    Field("IDV", v("idv"), { set("idv", it) }, keyboardType = KeyboardType.Decimal)
                    Field("NCB %", v("ncbPercentage"), { set("ncbPercentage", it) }, keyboardType = KeyboardType.Decimal)
                    Field("Risk location / address", v("riskLocationAddress"), { set("riskLocationAddress", it) }, singleLine = false)
                }

                SectionCard(title = "Premium") {
                    Field("Net premium (before GST)", v("netPremium"), { set("netPremium", it) }, keyboardType = KeyboardType.Decimal)
                    Field("GST", v("gst"), { set("gst", it) }, keyboardType = KeyboardType.Decimal)
                    Field(
                        "Total premium", v("totalPremium"), { set("totalPremium", it) }, keyboardType = KeyboardType.Decimal,
                        supporting = run {
                            val net = v("netPremium").replace(",", "").toDoubleOrNull()
                            val gst = v("gst").replace(",", "").toDoubleOrNull()
                            if (net != null && gst != null && v("totalPremium").isBlank()) "Net + GST = ${rupeesExact(net + gst)}" else null
                        },
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(selected = !commissionAsAmount, onClick = { commissionAsAmount = false }, label = { Text("Commission %") })
                        FilterChip(selected = commissionAsAmount, onClick = { commissionAsAmount = true }, label = { Text("Commission ₹") })
                    }
                    if (commissionAsAmount) {
                        Field("Commission amount (₹)", v("commissionAmount"), { set("commissionAmount", it) }, keyboardType = KeyboardType.Decimal)
                    } else {
                        Field(
                            "Commission % (of net premium)", v("commissionPercent"), { set("commissionPercent", it) }, keyboardType = KeyboardType.Decimal,
                            supporting = if (user?.isAdmin == true) commissionFor(v("netPremium"), v("commissionPercent"))?.let { "Commission ${rupeesExact(it)}" } else null,
                        )
                    }
                }

                SectionCard(title = "Documents") {
                    if (pickedPdf != null) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("To upload: ${pickedPdf!!.name}", modifier = Modifier.weight(1f))
                            IconButton(onClick = { pickedPdf = null }) { Icon(Icons.Outlined.Close, "Remove file") }
                        }
                    } else if (v("pdfFileName").isNotBlank()) {
                        Text("Uploaded: ${v("pdfFileName")}", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    OutlinedButton(onClick = { pdfPicker.launch(arrayOf("application/pdf", "image/*")) }, modifier = Modifier.fillMaxWidth()) {
                        Icon(Icons.Outlined.AttachFile, null)
                        Text(if (v("pdfLink").isBlank() && pickedPdf == null) "  Upload policy PDF" else "  Replace policy PDF")
                    }
                    Field("Or policy PDF link (Google Drive)", v("pdfLink"), { set("pdfLink", it) }, keyboardType = KeyboardType.Uri, error = errors["pdfLink"])
                    Field("Documents folder link (Google Drive)", v("documentsFolderLink"), { set("documentsFolderLink", it) }, keyboardType = KeyboardType.Uri, error = errors["documentsFolderLink"])
                }

                SectionCard(title = "Other") {
                    Field("Remark", v("remark"), { set("remark", it) }, singleLine = false)
                    Field("Entry by", v("entryBy"), { set("entryBy", it) })
                    Field("Checked by", v("checkedBy"), { set("checkedBy", it) })
                    if (isNew) Field("Notes", v("notes"), { set("notes", it) }, singleLine = false, minLines = 2)
                }

                PrimaryButton(if (editId != null) "Save changes" else "Save policy", saving) { save() }
            }
        }
    }

    if (inMenu) {
        body(modifier)
    } else {
        SubScreen(title, onBack, modifier) { padding -> body(Modifier.padding(padding)) }
    }
}

@Composable
fun ToggleRow(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
        Text(label, modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
        Switch(checked = checked, onCheckedChange = onChange)
    }
}
