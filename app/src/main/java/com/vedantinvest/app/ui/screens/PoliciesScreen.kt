package com.vedantinvest.app.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavHostController
import com.vedantinvest.app.data.Policy
import com.vedantinvest.app.domain.REMINDER_DAYS_AHEAD
import com.vedantinvest.app.domain.daysBetween
import com.vedantinvest.app.domain.displayStoredDate
import com.vedantinvest.app.domain.lineLabel
import com.vedantinvest.app.domain.lineOfBusiness
import com.vedantinvest.app.domain.matches
import com.vedantinvest.app.domain.parseDay
import com.vedantinvest.app.domain.premium
import com.vedantinvest.app.domain.rupees
import com.vedantinvest.app.domain.today
import com.vedantinvest.app.ui.LocalAppState
import com.vedantinvest.app.ui.Routes
import com.vedantinvest.app.ui.Section
import com.vedantinvest.app.ui.components.Badge
import com.vedantinvest.app.ui.components.EmptyState
import com.vedantinvest.app.ui.components.ErrorText
import com.vedantinvest.app.ui.components.Loading
import com.vedantinvest.app.ui.components.SearchField
import com.vedantinvest.app.ui.components.SectionCard
import com.vedantinvest.app.ui.components.Tone
import com.vedantinvest.app.data.CsvExport
import com.vedantinvest.app.domain.displayProductType
import androidx.compose.material.icons.outlined.FileDownload

private const val PAGE = 60

/** Every active policy, searchable and filtered by line of business */
@Composable
fun PoliciesScreen(nav: NavHostController, modifier: Modifier) {
    val app = LocalAppState.current
    val state by app.policies.collectAsStateWithLifecycle()
    val user by app.user.collectAsStateWithLifecycle()
    val context = androidx.compose.ui.platform.LocalContext.current
    var query by rememberSaveable { mutableStateOf("") }
    var line by rememberSaveable { mutableStateOf("") }
    var shown by rememberSaveable { mutableStateOf(PAGE) }

    val lines = remember(state.items) { state.items.map { lineLabel(it.lineOfBusiness()) }.distinct().sorted() }
    val filtered = remember(state.items, query, line) {
        state.items.filter { it.matches(query) && (line.isEmpty() || lineLabel(it.lineOfBusiness()) == line) }
    }

    Box(modifier.fillMaxSize()) {
        LazyColumn(contentPadding = PaddingValues(16.dp, 16.dp, 16.dp, 96.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            item { SearchField(query, { query = it; shown = PAGE }, "Search name, number, vehicle, phone") }
            item {
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(selected = line.isEmpty(), onClick = { line = "" }, label = { Text("All") })
                    lines.forEach { l -> FilterChip(selected = line == l, onClick = { line = if (line == l) "" else l }, label = { Text(l) }) }
                }
            }
            item { ErrorText(state.error) }
            if (state.loading) {
                item { Loading() }
            } else if (filtered.isEmpty()) {
                item {
                    EmptyState(
                        if (state.items.isEmpty()) "No policies yet" else "No policies match",
                        if (state.items.isEmpty()) "Add the first policy with the button below." else "Try another search or filter.",
                        Icons.Outlined.Description,
                    )
                }
            } else {
                item {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            "${filtered.size} ${if (filtered.size == 1) "policy" else "policies"} · ${rupees(filtered.filterNot { it.isOthersPolicy }.sumOf { it.premium() })}",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.weight(1f),
                        )
                        // As on the website: admins export the policies shown, as CSV
                        if (user?.isAdmin == true) {
                            androidx.compose.material3.TextButton(onClick = {
                                CsvExport.share(
                                    context, "policies.csv",
                                    listOf("Name", "Product Type", "Company", "Policy Number", "Start Date", "Expiry Date", "Premium Amount", "Remarks"),
                                    filtered.map { p ->
                                        listOf(
                                            p.policyholderName, displayProductType(p.productType).ifBlank { "General" }, p.insuranceCompany,
                                            p.policyNumber, p.startDate, p.expiryDate, p.data["premiumAmount"], p.remark,
                                        )
                                    },
                                )
                            }) {
                                Icon(Icons.Outlined.FileDownload, null)
                                Text("  Export")
                            }
                        }
                    }
                }
                items(filtered.take(shown), key = { it.id }) { policy -> PolicyCard(policy) { nav.navigate(Routes.policy(policy.id)) } }
                if (filtered.size > shown) {
                    item {
                        androidx.compose.material3.TextButton(onClick = { shown += PAGE }, modifier = Modifier.padding(4.dp)) {
                            Text("Show ${minOf(PAGE, filtered.size - shown)} more")
                        }
                    }
                }
            }
        }
        ExtendedFloatingActionButton(
            onClick = { nav.navigate(Section.AddPolicy.route) },
            icon = { Icon(Icons.Outlined.Add, null) },
            text = { Text("Add policy") },
            modifier = Modifier.align(Alignment.BottomEnd).padding(16.dp),
        )
    }
}

/** Expired, due soon or renewed, from the expiry date */
@Composable
fun ExpiryBadge(policy: Policy) {
    if (policy.renewedForExpiry.isNotBlank() && policy.renewedForExpiry == policy.expiryDate) {
        Badge("Renewed", Tone.Success)
        return
    }
    val expiry = parseDay(policy.expiryDate) ?: return
    val days = daysBetween(today(), expiry)
    when {
        days < 0 -> Badge("Expired", Tone.Danger)
        days <= REMINDER_DAYS_AHEAD -> Badge(if (days == 0L) "Expires today" else "Expires in $days days", Tone.Warning)
    }
}

@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
fun PolicyCard(policy: Policy, onClick: () -> Unit) {
    SectionCard(onClick = onClick) {
        Row(verticalAlignment = Alignment.Top) {
            Column(Modifier.weight(1f)) {
                Text(policy.policyholderName.ifBlank { "Unnamed" }, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    listOf(com.vedantinvest.app.domain.displayProductType(policy.productType), policy.insuranceCompany).filter { it.isNotBlank() }.joinToString(" · ").ifBlank { "No details" },
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Text(rupees(policy.premium()), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
        }
        Text(
            listOf(policy.policyNumber, policy.registrationNo).filter { it.isNotBlank() }.joinToString(" · ") +
                "  ·  Expires ${displayStoredDate(policy.expiryDate)}",
            style = MaterialTheme.typography.bodySmall,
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
    }
}
