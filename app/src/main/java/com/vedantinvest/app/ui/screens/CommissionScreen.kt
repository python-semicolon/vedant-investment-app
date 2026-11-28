package com.vedantinvest.app.ui.screens

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AccountBalanceWallet
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavHostController
import com.vedantinvest.app.data.Policy
import com.vedantinvest.app.data.PolicyRepository
import com.vedantinvest.app.domain.CommissionEntry
import com.vedantinvest.app.domain.CommissionStatus
import com.vedantinvest.app.domain.commissionEntry
import com.vedantinvest.app.domain.commissionFor
import com.vedantinvest.app.domain.displayStoredDate
import com.vedantinvest.app.domain.financialYearLabel
import com.vedantinvest.app.domain.financialYearMonths
import com.vedantinvest.app.domain.financialYearOf
import com.vedantinvest.app.domain.lineLabel
import com.vedantinvest.app.domain.lineOfBusiness
import com.vedantinvest.app.domain.rupeesExact
import com.vedantinvest.app.domain.summariseByLine
import com.vedantinvest.app.domain.summariseByMonth
import com.vedantinvest.app.domain.today
import com.vedantinvest.app.ui.LocalAppState
import com.vedantinvest.app.ui.components.Badge
import com.vedantinvest.app.ui.components.EmptyState
import com.vedantinvest.app.ui.components.Field
import com.vedantinvest.app.ui.components.Loading
import com.vedantinvest.app.ui.components.SectionCard
import com.vedantinvest.app.ui.components.StatCard
import com.vedantinvest.app.ui.components.Tone
import com.vedantinvest.app.ui.components.rememberRunner
import java.time.Month
import java.time.format.TextStyle
import java.util.Locale

/**
 * Commission by financial year (April to March): staff fill in the net premium and the
 * commission % or ₹; only admins see the amounts, month by month and per line of business.
 */
@Composable
fun CommissionScreen(nav: NavHostController, modifier: Modifier) {
    val app = LocalAppState.current
    val user by app.user.collectAsStateWithLifecycle()
    val policies by app.policies.collectAsStateWithLifecycle()
    val lapsed by app.lapsed.collectAsStateWithLifecycle()
    val isAdmin = user?.isAdmin == true
    val runner = rememberRunner()

    val lapsedIds = remember(policies.items, lapsed.items) {
        val active = policies.items.map { it.id }.toSet()
        lapsed.items.filter { it.id !in active }.map { it.id }.toSet()
    }
    val entries = remember(policies.items, lapsed.items) {
        (policies.items + lapsed.items.filter { it.id in lapsedIds })
            .map(::commissionEntry)
            .filter { it.monthKey != null && (!it.policy.isOthersPolicy || it.status != CommissionStatus.MissingCommission) }
    }
    val years = remember(entries) { entries.map { financialYearOf(it.monthKey!!) }.distinct().sortedDescending() }
    val currentFy = today().let { if (it.monthValue >= 4) it.year else it.year - 1 }
    var year by rememberSaveable { mutableStateOf(currentFy) }
    var view by rememberSaveable { mutableStateOf(if (isAdmin) "calculated" else "pending") }
    var line by rememberSaveable { mutableStateOf("") }
    var editing by remember { mutableStateOf<Policy?>(null) }

    val inYear = entries.filter { financialYearOf(it.monthKey!!) == year }
    val inLine = inYear.filter { line.isEmpty() || lineLabel(it.policy.lineOfBusiness()) == line }
    val calculated = inLine.filter { it.status == CommissionStatus.Calculated }
    val pending = inLine.filter { it.status != CommissionStatus.Calculated }
    val shown = (if (view == "calculated") calculated else pending).sortedBy { it.policy.startDate }

    LazyColumn(modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item {
            Text(if (isAdmin) "Commission statement" else "Commission entry", style = MaterialTheme.typography.titleLarge)
            Text("Booked in the month the policy starts. Commission is a % of the net premium, or an amount in rupees.", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
        }
        if (policies.loading) {
            item { Loading() }
            return@LazyColumn
        }
        item {
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                (listOf(currentFy) + years).distinct().sortedDescending().forEach { fy ->
                    FilterChip(selected = fy == year, onClick = { year = fy }, label = { Text(financialYearLabel(fy)) })
                }
            }
        }
        val lines = summariseByLine(inYear)
        item {
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(selected = line.isEmpty(), onClick = { line = "" }, label = { Text("All lines") })
                lines.forEach { l -> FilterChip(selected = line == l.key, onClick = { line = if (line == l.key) "" else l.key }, label = { Text(l.key) }) }
            }
        }
        if (isAdmin) {
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    StatCard("Commission", rupeesExact(calculated.sumOf { it.commission }), Modifier.weight(1f), "${calculated.size} policies", Tone.Success)
                    val net = calculated.sumOf { it.netPremium ?: 0.0 }
                    StatCard("Net premium", rupeesExact(net), Modifier.weight(1f), if (net > 0) "Avg. rate ${"%.2f".format(calculated.filter { it.netPremium != null }.sumOf { it.commission } / net * 100)}%" else "No rate yet", Tone.Brand)
                }
            }
            item {
                SectionCard(title = "Month by month") {
                    summariseByMonth(inLine, financialYearMonths(year)).forEach { row ->
                        val month = Month.of(row.key.substringAfter('-').toInt()).getDisplayName(TextStyle.SHORT, Locale.ENGLISH) + " " + row.key.substringBefore('-')
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(month, modifier = Modifier.weight(1f))
                            if (row.pending > 0) Badge("${row.pending} to fill", Tone.Warning, Modifier)
                            Text("  ${rupeesExact(row.commission)}", fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            }
            if (line.isEmpty() && lines.isNotEmpty()) {
                item {
                    SectionCard(title = "By line of business") {
                        val max = lines.maxOf { it.commission }.coerceAtLeast(1.0)
                        lines.forEach { l ->
                            BarRow(
                                l.key,
                                "${rupeesExact(l.commission)}${l.averageRate?.let { " · ${"%.1f".format(it)}%" }.orEmpty()}",
                                (l.commission / max).toFloat(),
                            )
                            Text(
                                "${l.policies} policies · premium ${rupeesExact(l.premium)}${if (l.pending > 0) " · ${l.pending} to fill" else ""}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(selected = view == "pending", onClick = { view = "pending" }, label = { Text("To fill ${pending.size}") })
                FilterChip(selected = view == "calculated", onClick = { view = "calculated" }, label = { Text("${if (isAdmin) "With commission" else "Filled"} ${calculated.size}") })
            }
        }
        if (shown.isEmpty()) {
            item { EmptyState(if (view == "pending") "Nothing to fill in" else "No commission yet", "For ${financialYearLabel(year)}.", Icons.Outlined.AccountBalanceWallet) }
        }
        items(shown, key = { it.policy.id }) { entry -> EntryCard(entry, isAdmin, entry.policy.id in lapsedIds) { editing = entry.policy } }
    }

    editing?.let { policy ->
        CommissionDialog(policy, isAdmin, onDismiss = { editing = null }) { updates ->
            editing = null
            runner.run("Commission saved") {
                if (policy.id in lapsedIds) PolicyRepository.updateLapsed(policy.id, updates)
                else PolicyRepository.update(policy, updates, user)
            }
        }
    }
}

@Composable
private fun EntryCard(entry: CommissionEntry, isAdmin: Boolean, isLapsed: Boolean, onEdit: () -> Unit) {
    val p = entry.policy
    SectionCard(onClick = onEdit) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(p.policyholderName, style = MaterialTheme.typography.titleMedium)
                Text(
                    listOf(p.productType, p.insuranceCompany, "starts ${displayStoredDate(p.startDate)}").filter { it.isNotBlank() }.joinToString(" · "),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            when (entry.status) {
                CommissionStatus.Calculated -> if (isAdmin) Text(rupeesExact(entry.commission), fontWeight = FontWeight.SemiBold) else Badge("Filled", Tone.Success)
                CommissionStatus.MissingCommission -> Badge("Commission missing", Tone.Warning)
                CommissionStatus.MissingNetPremium -> Badge("Net premium missing", Tone.Warning)
            }
        }
        Text(
            listOfNotNull(
                entry.netPremium?.let { "Net ${rupeesExact(it)}" },
                if (entry.isAmount) (if (isAdmin) "Commission entered in ₹" else null) else entry.percent?.let { "$it%" },
                if (isLapsed) "Lapsed" else null,
            ).joinToString(" · ").ifBlank { "Tap to fill in" },
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun CommissionDialog(policy: Policy, isAdmin: Boolean, onDismiss: () -> Unit, onSave: (Map<String, Any?>) -> Unit) {
    var net by rememberSaveable { mutableStateOf(policy.netPremium) }
    var asAmount by rememberSaveable { mutableStateOf(policy.commissionAmount.isNotBlank()) }
    var percent by rememberSaveable { mutableStateOf(policy.commissionPercent) }
    var amount by rememberSaveable { mutableStateOf(policy.commissionAmount) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(policy.policyholderName) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Field("Net premium (before GST)", net, { net = it }, keyboardType = KeyboardType.Decimal)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(selected = !asAmount, onClick = { asAmount = false }, label = { Text("%") })
                    FilterChip(selected = asAmount, onClick = { asAmount = true }, label = { Text("₹") })
                }
                if (asAmount) Field("Commission amount (₹)", amount, { amount = it }, keyboardType = KeyboardType.Decimal)
                else Field(
                    "Commission % of net premium", percent, { percent = it }, keyboardType = KeyboardType.Decimal,
                    supporting = if (isAdmin) commissionFor(net, percent)?.let { "Commission ${rupeesExact(it)}" } else null,
                )
            }
        },
        confirmButton = {
            TextButton(onClick = {
                // The tab in use replaces the other value
                onSave(
                    mapOf(
                        "netPremium" to net.trim(),
                        "commissionPercent" to if (asAmount) "" else percent.trim(),
                        "commissionAmount" to if (asAmount) amount.trim() else "",
                    ),
                )
            }) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}
