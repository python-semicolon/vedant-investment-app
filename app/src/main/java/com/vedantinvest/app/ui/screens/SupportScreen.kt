package com.vedantinvest.app.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.vedantinvest.app.BuildConfig
import com.vedantinvest.app.ui.components.SectionCard
import com.vedantinvest.app.ui.components.email
import com.vedantinvest.app.ui.components.open

private val FAQS = listOf(
    "How do I add a new policy?" to "Open Add Policy from the menu, fill in the details (name and product type are required) and tap Save policy. Choose the client's folder at the top so it shows on their shared link.",
    "How do I edit a policy?" to "Open the policy from Policies and tap the pencil at the top.",
    "How do reminders work?" to "Reminders lists policies from 30 days before expiry until 10 days after. From there you can send a WhatsApp reminder, renew the policy, or mark it lapsed.",
    "What happens when I mark a policy lapsed?" to "It moves to Lapsed with the reason you give, and counts as a lapse on the Renewal Tracker. It can be restored from Lapsed.",
    "Who can see a task?" to "Only the person who created it, the person it's assigned to, and anyone added as a participant or observer.",
    "When is the sign-in code needed?" to "From 9 AM to 6 PM (IST) a 6-digit code is emailed after your password. At other times the password is enough.",
    "Why can't I see commission amounts?" to "Staff fill in the net premium and commission %, and only admins see the amounts.",
)

@Composable
fun SupportScreen(modifier: Modifier) {
    val context = LocalContext.current
    var open by rememberSaveable { mutableStateOf<Int?>(null) }
    LazyColumn(modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item {
            SectionCard(title = "Contact support") {
                Text("Write to us and we'll get back to you.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                OutlinedButton(onClick = { context.email("support@vedantinvest.com", "Vedant app support") }) { Text("Email support@vedantinvest.com") }
                OutlinedButton(onClick = { context.open(BuildConfig.API_BASE_URL) }) { Text("Open the website") }
            }
        }
        item { Text("Common questions", style = MaterialTheme.typography.titleMedium) }
        items(FAQS.size) { index ->
            val (question, answer) = FAQS[index]
            SectionCard(onClick = { open = if (open == index) null else index }) {
                Text(question, style = MaterialTheme.typography.titleSmall)
                if (open == index) Text(answer)
            }
        }
        item { Text("Version ${BuildConfig.VERSION_NAME}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
    }
}

