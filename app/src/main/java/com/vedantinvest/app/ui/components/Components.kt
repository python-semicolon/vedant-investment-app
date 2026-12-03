package com.vedantinvest.app.ui.components

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Call
import androidx.compose.material.icons.outlined.Clear
import androidx.compose.material.icons.outlined.Email
import androidx.compose.material.icons.outlined.Event
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuAnchorType
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.vedantinvest.app.domain.display
import com.vedantinvest.app.domain.iso
import com.vedantinvest.app.domain.parseDay
import com.vedantinvest.app.domain.telNumber
import com.vedantinvest.app.domain.whatsappLink
import com.vedantinvest.app.domain.whatsappNumber
import com.vedantinvest.app.R
import com.vedantinvest.app.ui.theme.Accent
import com.vedantinvest.app.ui.theme.Danger
import com.vedantinvest.app.ui.theme.Info
import com.vedantinvest.app.ui.theme.Success
import com.vedantinvest.app.ui.theme.Warning
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset

/** Short messages at the bottom of the screen, like the website's toasts */
val LocalSnackbar = staticCompositionLocalOf<SnackbarHostState> { error("No snackbar host") }

enum class Tone { Neutral, Info, Success, Warning, Danger, Accent, Brand }

@Composable
fun Tone.color(): Color = when (this) {
    Tone.Neutral -> MaterialTheme.colorScheme.onSurfaceVariant
    Tone.Info -> Info
    Tone.Success -> Success
    Tone.Warning -> Warning
    Tone.Danger -> Danger
    Tone.Accent -> Accent
    Tone.Brand -> MaterialTheme.colorScheme.primary
}

@Composable
fun Badge(text: String, tone: Tone = Tone.Neutral, modifier: Modifier = Modifier) {
    val color = tone.color()
    Surface(color = color.copy(alpha = 0.12f), contentColor = color, shape = RoundedCornerShape(50), modifier = modifier) {
        Text(
            text,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 3.dp),
        )
    }
}

/** A white card with an optional title, the building block of every screen */
@Composable
fun SectionCard(
    modifier: Modifier = Modifier,
    title: String? = null,
    action: (@Composable RowScope.() -> Unit)? = null,
    onClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val cardModifier = modifier.fillMaxWidth()
    val colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
    val border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    val body: @Composable ColumnScope.() -> Unit = {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (title != null || action != null) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (title != null) Text(title, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                    action?.invoke(this)
                }
            }
            content()
        }
    }
    if (onClick != null) {
        Card(onClick = onClick, modifier = cardModifier, colors = colors, border = border, shape = RoundedCornerShape(16.dp), content = body)
    } else {
        Card(modifier = cardModifier, colors = colors, border = border, shape = RoundedCornerShape(16.dp), content = body)
    }
}

/** A label and its value, one per line, as on the website's detail views */
@Composable
fun DetailRow(label: String, value: String?, valueTone: Tone? = null) {
    if (value.isNullOrBlank()) return
    Row(Modifier.fillMaxWidth()) {
        Text(
            label,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.width(132.dp),
        )
        Text(
            value,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.Medium,
            color = valueTone?.color() ?: MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.weight(1f),
        )
    }
}

@Composable
fun StatCard(label: String, value: String, modifier: Modifier = Modifier, subtitle: String? = null, tone: Tone = Tone.Brand, icon: ImageVector? = null, onClick: (() -> Unit)? = null) {
    SectionCard(modifier = modifier.heightIn(min = 104.dp), onClick = onClick) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(label, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (icon != null) Icon(icon, null, tint = tone.color(), modifier = Modifier.size(20.dp))
        }
        Text(value, style = MaterialTheme.typography.headlineSmall, color = MaterialTheme.colorScheme.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis)
        if (subtitle != null) Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2)
    }
}

@Composable
fun EmptyState(title: String, message: String? = null, icon: ImageVector? = null, modifier: Modifier = Modifier) {
    Column(
        modifier.fillMaxWidth().padding(vertical = 40.dp, horizontal = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (icon != null) Icon(icon, null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(40.dp))
        Text(title, style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
        if (message != null) Text(message, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
    }
}

@Composable
fun Loading(modifier: Modifier = Modifier) {
    Box(modifier.fillMaxWidth().padding(48.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
}

@Composable
fun ErrorText(message: String?) {
    if (message.isNullOrBlank()) return
    Surface(color = Danger.copy(alpha = 0.1f), contentColor = Danger, shape = RoundedCornerShape(12.dp), modifier = Modifier.fillMaxWidth()) {
        Text(message, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(12.dp))
    }
}

@Composable
fun SearchField(value: String, onValueChange: (String) -> Unit, placeholder: String, modifier: Modifier = Modifier) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        placeholder = { Text(placeholder) },
        leadingIcon = { Icon(Icons.Outlined.Search, null) },
        trailingIcon = {
            if (value.isNotEmpty()) IconButton(onClick = { onValueChange("") }) { Icon(Icons.Outlined.Clear, "Clear search") }
        },
        singleLine = true,
        shape = RoundedCornerShape(12.dp),
        modifier = modifier.fillMaxWidth(),
    )
}

@Composable
fun Field(
    label: String,
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    error: String? = null,
    keyboardType: KeyboardType = KeyboardType.Text,
    singleLine: Boolean = true,
    minLines: Int = 1,
    placeholder: String? = null,
    supporting: String? = null,
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        label = { Text(label) },
        placeholder = placeholder?.let { { Text(it) } },
        isError = error != null,
        supportingText = (error ?: supporting)?.let { { Text(it) } },
        keyboardOptions = KeyboardOptions(keyboardType = keyboardType),
        singleLine = singleLine,
        minLines = minLines,
        shape = RoundedCornerShape(12.dp),
        modifier = modifier.fillMaxWidth(),
    )
}

/** A choice from a list; [allowCustom] lets people type a value that isn't listed */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChoiceField(
    label: String,
    value: String,
    options: List<Pair<String, String>>, // value to label
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    allowCustom: Boolean = false,
    error: String? = null,
) {
    var expanded by remember { mutableStateOf(false) }
    val shown = options.firstOrNull { it.first == value }?.second ?: value
    ExposedDropdownMenuBox(expanded = expanded, onExpandedChange = { expanded = it }, modifier = modifier.fillMaxWidth()) {
        OutlinedTextField(
            value = shown,
            onValueChange = { if (allowCustom) onValueChange(it) },
            readOnly = !allowCustom,
            label = { Text(label) },
            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded) },
            isError = error != null,
            supportingText = error?.let { { Text(it) } },
            singleLine = true,
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier.fillMaxWidth().menuAnchor(if (allowCustom) MenuAnchorType.PrimaryEditable else MenuAnchorType.PrimaryNotEditable),
        )
        val filtered = if (allowCustom && value.isNotBlank()) options.filter { it.second.contains(value, ignoreCase = true) } else options
        ExposedDropdownMenu(expanded = expanded && filtered.isNotEmpty(), onDismissRequest = { expanded = false }) {
            filtered.forEach { (optionValue, optionLabel) ->
                DropdownMenuItem(text = { Text(optionLabel) }, onClick = {
                    onValueChange(optionValue)
                    expanded = false
                })
            }
        }
    }
}

fun simpleOptions(values: List<String>) = values.map { it to it }

/** A calendar day stored as yyyy-MM-dd, picked from a calendar */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DateField(label: String, value: String, onValueChange: (String) -> Unit, modifier: Modifier = Modifier, error: String? = null, clearable: Boolean = true) {
    var open by remember { mutableStateOf(false) }
    val day = parseDay(value)
    Box(modifier.fillMaxWidth()) {
        OutlinedTextField(
            value = day?.display() ?: value,
            onValueChange = {},
            readOnly = true,
            label = { Text(label) },
            trailingIcon = {
                Row {
                    if (clearable && value.isNotBlank()) IconButton(onClick = { onValueChange("") }) { Icon(Icons.Outlined.Clear, "Clear $label") }
                    IconButton(onClick = { open = true }) { Icon(Icons.Outlined.Event, "Pick $label") }
                }
            },
            isError = error != null,
            supportingText = error?.let { { Text(it) } },
            singleLine = true,
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier.fillMaxWidth(),
        )
        // The whole field opens the calendar, except the buttons on the right
        Box(Modifier.matchParentSize().padding(end = if (clearable && value.isNotBlank()) 96.dp else 48.dp).clickable { open = true })
    }
    if (open) {
        val state = rememberDatePickerState(
            initialSelectedDateMillis = (day ?: LocalDate.now()).atStartOfDay().toInstant(ZoneOffset.UTC).toEpochMilli(),
        )
        DatePickerDialog(
            onDismissRequest = { open = false },
            confirmButton = {
                TextButton(onClick = {
                    state.selectedDateMillis?.let { onValueChange(Instant.ofEpochMilli(it).atZone(ZoneOffset.UTC).toLocalDate().iso()) }
                    open = false
                }) { Text("OK") }
            },
            dismissButton = { TextButton(onClick = { open = false }) { Text("Cancel") } },
        ) { DatePicker(state = state) }
    }
}

@Composable
fun ConfirmDialog(
    title: String,
    message: String,
    confirmLabel: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    destructive: Boolean = false,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { Text(message) },
        confirmButton = {
            TextButton(onClick = onConfirm) {
                Text(confirmLabel, color = if (destructive) Danger else MaterialTheme.colorScheme.primary)
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

/** Asks for one piece of text (a lapse reason, a folder name, ...) */
@Composable
fun TextPromptDialog(
    title: String,
    label: String,
    confirmLabel: String,
    onConfirm: (String) -> Unit,
    onDismiss: () -> Unit,
    initial: String = "",
    message: String? = null,
    required: Boolean = true,
    keyboardType: KeyboardType = KeyboardType.Text,
) {
    var text by rememberSaveable { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                if (message != null) Text(message)
                Field(label, text, { text = it }, keyboardType = keyboardType)
            }
        },
        confirmButton = {
            TextButton(onClick = { onConfirm(text.trim()) }, enabled = !required || text.isNotBlank()) { Text(confirmLabel) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

fun Context.open(url: String) {
    try {
        startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    } catch (_: ActivityNotFoundException) {
    }
}

fun Context.dial(phone: String) {
    try {
        startActivity(Intent(Intent.ACTION_DIAL, Uri.parse("tel:$phone")))
    } catch (_: ActivityNotFoundException) {
    }
}

fun Context.email(address: String, subject: String? = null, body: String? = null) {
    val uri = Uri.parse("mailto:${Uri.encode(address)}" + buildList {
        subject?.let { add("subject=${Uri.encode(it)}") }
        body?.let { add("body=${Uri.encode(it)}") }
    }.takeIf { it.isNotEmpty() }?.joinToString("&", prefix = "?").orEmpty())
    try {
        startActivity(Intent(Intent.ACTION_SENDTO, uri))
    } catch (_: ActivityNotFoundException) {
    }
}

fun Context.shareText(text: String) {
    startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text), null))
}

private val WHATSAPP_PACKAGES = listOf("com.whatsapp", "com.whatsapp.w4b")
val WhatsAppGreen = Color(0xFF25D366)

/**
 * Opens WhatsApp (or WhatsApp Business) with the message typed in, ready to send. With a valid
 * number it opens that chat; without one, WhatsApp asks who to send it to. If WhatsApp isn't
 * installed the wa.me link opens in the browser. Returns false if nothing could be opened.
 */
fun Context.sendWhatsApp(phone: String?, message: String): Boolean {
    val installed = WHATSAPP_PACKAGES.filter { pkg ->
        runCatching { packageManager.getPackageInfo(pkg, 0) }.isSuccess
    }
    val number = whatsappNumber(phone)
    fun intentFor(pkg: String?): Intent = if (number != null) {
        Intent(Intent.ACTION_VIEW, Uri.parse("https://api.whatsapp.com/send?phone=$number&text=${Uri.encode(message)}"))
    } else {
        Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, message)
    }.apply { pkg?.let(::setPackage) }

    return try {
        when {
            installed.size == 1 -> startActivity(intentFor(installed.first()))
            // Both WhatsApp and WhatsApp Business: let the user pick which one sends it
            installed.size > 1 -> startActivity(
                Intent.createChooser(intentFor(installed.first()), "Send with")
                    .putExtra(Intent.EXTRA_INITIAL_INTENTS, installed.drop(1).map { intentFor(it) }.toTypedArray()),
            )
            number != null -> startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(whatsappLink(phone, message))))
            else -> return false
        }
        true
    } catch (_: ActivityNotFoundException) {
        false
    }
}

/** WhatsApp's own mark, in its green */
@Composable
fun WhatsAppIcon(modifier: Modifier = Modifier, tint: Color = WhatsAppGreen) {
    Icon(painterResource(R.drawable.ic_whatsapp), "WhatsApp", modifier = modifier, tint = tint)
}

/** A full-width "send on WhatsApp" button with the message ready to go */
@Composable
fun WhatsAppButton(label: String, phone: String?, message: String, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val snackbar = LocalSnackbar.current
    val scope = rememberCoroutineScope()
    Button(
        onClick = {
            if (!context.sendWhatsApp(phone, message)) {
                scope.launch { snackbar.showSnackbar("WhatsApp isn't installed on this phone") }
            }
        },
        colors = ButtonDefaults.buttonColors(containerColor = WhatsAppGreen, contentColor = Color.White),
        modifier = modifier.fillMaxWidth(),
    ) {
        WhatsAppIcon(Modifier.size(20.dp), tint = Color.White)
        Text("  $label")
    }
}

/** Call, WhatsApp and email buttons for a client or lead */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
fun ContactButtons(phone: String?, email: String?, message: String, subject: String, showWhatsApp: Boolean = true) {
    val context = LocalContext.current
    val number = telNumber(phone)
    val hasWhatsApp = showWhatsApp && whatsappNumber(phone) != null
    val hasEmail = !email.isNullOrBlank() && email.contains("@")
    if (number == null && !hasWhatsApp && !hasEmail) return
    // Labelled buttons, so it's clear what each one does
    androidx.compose.foundation.layout.FlowRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        if (number != null) {
            androidx.compose.material3.FilledTonalButton(onClick = { context.dial(number) }) {
                Icon(Icons.Outlined.Call, null, Modifier.size(18.dp))
                Text("  Call")
            }
        }
        if (hasWhatsApp) {
            androidx.compose.material3.FilledTonalButton(onClick = { context.sendWhatsApp(phone, message) }) {
                WhatsAppIcon(Modifier.size(18.dp))
                Text("  WhatsApp")
            }
        }
        if (hasEmail) {
            androidx.compose.material3.FilledTonalButton(onClick = { context.email(email!!.trim(), subject, message) }) {
                Icon(Icons.Outlined.Email, null, Modifier.size(18.dp))
                Text("  Email")
            }
        }
    }
}

/**
 * Runs a database change, shows a message when it's done or fails, and reports whether it's
 * running so buttons can be disabled meanwhile.
 */
class Runner(private val scope: CoroutineScope, private val snackbar: SnackbarHostState) {
    var busy by mutableStateOf(false)
        private set

    fun run(success: String?, failure: String = "Something went wrong. Please try again.", onDone: () -> Unit = {}, action: suspend () -> Unit) {
        if (busy) return
        busy = true
        scope.launch {
            val result = runCatching { action() }
            busy = false
            result.onSuccess {
                onDone()
                if (success != null) snackbar.showSnackbar(success)
            }.onFailure { error ->
                snackbar.showSnackbar(error.message?.takeIf { it.length < 140 && error is IllegalStateException } ?: failure)
            }
        }
    }

    fun say(message: String) {
        scope.launch { snackbar.showSnackbar(message) }
    }
}

@Composable
fun rememberRunner(): Runner {
    val scope = rememberCoroutineScope()
    val snackbar = LocalSnackbar.current
    return remember(scope, snackbar) { Runner(scope, snackbar) }
}

@Composable
fun SpacerH(height: Int) = Spacer(Modifier.height(height.dp))

@Composable
fun FullScreenLoading() {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
}

/**
 * A card whose fields are hidden until opened, for optional details, so forms show only what
 * most people need. [startOpen] opens it when it already has something filled in.
 */
@Composable
fun CollapsibleCard(title: String, hint: String, startOpen: Boolean = false, content: @Composable ColumnScope.() -> Unit) {
    var open by rememberSaveable(title) { mutableStateOf(startOpen) }
    SectionCard {
        // Only the header opens and closes it, so tapping between fields doesn't
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().clickable { open = !open }.padding(vertical = 4.dp)) {
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleMedium)
                if (!open) Text(hint, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Text(if (open) "Hide ▲" else "Show ▼", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
        }
        if (open) content()
    }
}
