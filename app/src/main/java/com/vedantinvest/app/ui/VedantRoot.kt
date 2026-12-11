package com.vedantinvest.app.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.Logout
import androidx.compose.material.icons.outlined.AccountBalanceWallet
import androidx.compose.material.icons.outlined.AddCircleOutline
import androidx.compose.material.icons.outlined.Dashboard
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.EventBusy
import androidx.compose.material.icons.outlined.FolderShared
import androidx.compose.material.icons.outlined.HealthAndSafety
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.NotificationsActive
import androidx.compose.material.icons.outlined.Repeat
import androidx.compose.material.icons.outlined.RestoreFromTrash
import androidx.compose.material.icons.outlined.SupportAgent
import androidx.compose.material.icons.outlined.TaskAlt
import androidx.compose.material.icons.outlined.TrackChanges
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.vedantinvest.app.data.AppUser
import com.vedantinvest.app.domain.unreadMessageCount
import com.vedantinvest.app.ui.components.FullScreenLoading
import com.vedantinvest.app.ui.components.LocalSnackbar
import com.vedantinvest.app.ui.screens.ActivityLogScreen
import com.vedantinvest.app.ui.screens.ClaimsScreen
import com.vedantinvest.app.ui.screens.ClientFolderScreen
import com.vedantinvest.app.ui.screens.ClientFoldersScreen
import com.vedantinvest.app.ui.screens.CommissionScreen
import com.vedantinvest.app.ui.screens.DashboardScreen
import com.vedantinvest.app.ui.screens.HomeScreen
import com.vedantinvest.app.ui.components.ConfirmDialog
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Handshake
import androidx.compose.material3.TextButton
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.vedantinvest.app.ui.screens.LapsedScreen
import com.vedantinvest.app.ui.screens.LeadDetailScreen
import com.vedantinvest.app.ui.screens.LeadFormScreen
import com.vedantinvest.app.ui.screens.LeadsScreen
import com.vedantinvest.app.ui.screens.LoginScreen
import com.vedantinvest.app.ui.screens.PoliciesScreen
import com.vedantinvest.app.ui.screens.PolicyDetailScreen
import com.vedantinvest.app.ui.screens.PolicyFormScreen
import com.vedantinvest.app.ui.screens.RemindersScreen
import com.vedantinvest.app.ui.screens.RenewalTrackerScreen
import com.vedantinvest.app.ui.screens.RestoreScreen
import com.vedantinvest.app.ui.screens.SupportScreen
import com.vedantinvest.app.ui.screens.TaskDetailScreen
import com.vedantinvest.app.ui.screens.TaskFormScreen
import com.vedantinvest.app.ui.screens.TasksScreen
import kotlinx.coroutines.launch

/** The shared lists and signed-in user, for every screen */
val LocalAppState = staticCompositionLocalOf<AppState> { error("No app state") }

/**
 * The app's sections. Each one is a big button on Home; the five most used are also in the
 * bottom bar. Others open with a back arrow to Home.
 */
enum class Section(
    val route: String,
    val title: String,
    val icon: ImageVector,
    val hint: String,
    val adminOnly: Boolean = false,
) {
    Home("home", "Home", Icons.Outlined.Home, "Start here"),
    Policies("policies", "Policies", Icons.Outlined.Description, "Find any policy"),
    AddPolicy("policy/new", "Add Policy", Icons.Outlined.AddCircleOutline, "Save a new policy"),
    Tasks("tasks", "Tasks", Icons.Outlined.TaskAlt, "Work to do and chat"),
    Reminders("reminders", "Reminders", Icons.Outlined.NotificationsActive, "Renewals due, follow-ups"),
    Leads("leads", "Leads", Icons.Outlined.TrackChanges, "New customers"),
    StayInTouch("touch", "Stay in Touch", Icons.Outlined.Handshake, "Call clients 3 times a quarter"),
    ClientFolders("folders", "Client Folders", Icons.Outlined.FolderShared, "Each client's policies"),
    Claims("claims", "Claims", Icons.Outlined.HealthAndSafety, "Claims in progress, settled"),
    Commission("commission", "Commission", Icons.Outlined.AccountBalanceWallet, "Fill in commission"),
    Dashboard("dashboard", "Reports", Icons.Outlined.Dashboard, "Business numbers"),
    Renewals("renewals", "Renewal Tracker", Icons.Outlined.Repeat, "Who renews, who lapses", adminOnly = true),
    Lapsed("lapsed", "Lapsed", Icons.Outlined.EventBusy, "Policies not renewed"),
    ActivityLog("activity", "Activity", Icons.Outlined.History, "Who changed what"),
    Restore("restore", "Deleted Policies", Icons.Outlined.RestoreFromTrash, "Bring a policy back"),
    Support("support", "Help", Icons.Outlined.SupportAgent, "How to, and contact"),
}

/** The bottom bar: the same five buttons on every main screen */
private val BOTTOM_SECTIONS = listOf(Section.Home, Section.Policies, Section.AddPolicy, Section.Tasks, Section.Reminders)

@Composable
fun VedantRoot(state: AppState = viewModel()) {
    val user by state.user.collectAsStateWithLifecycle()
    val restoring by state.restoring.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    CompositionLocalProvider(LocalAppState provides state, LocalSnackbar provides snackbar) {
        when {
            restoring -> FullScreenLoading()
            user == null -> Scaffold(snackbarHost = { SnackbarHost(snackbar) }) { padding ->
                LoginScreen(onSignedIn = state::signedIn, modifier = Modifier.padding(padding))
            }
            else -> MainShell(user!!, state, snackbar)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun MainShell(user: AppUser, state: AppState, snackbar: SnackbarHostState) {
    val nav = rememberNavController()
    val backStack by nav.currentBackStackEntryAsState()
    val route = backStack?.destination?.route
    val section = Section.entries.firstOrNull { it.route == route }
    // Add Policy is a form: it has its own back arrow and no bars
    val topLevel = section?.takeIf { it != Section.AddPolicy }
    val inBottomBar = topLevel in BOTTOM_SECTIONS
    val tasks by state.tasks.collectAsStateWithLifecycle()
    val unread = tasks.items.sumOf { unreadMessageCount(it, user.userId) }
    var confirmSignOut by remember { mutableStateOf(false) }

    // Every section is one tap from Home, and back from a section goes to Home
    val go: (Section) -> Unit = { target ->
        nav.navigate(target.route) {
            popUpTo(Section.Home.route) { saveState = true }
            launchSingleTop = true
            restoreState = true
        }
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbar) },
        topBar = {
            if (topLevel != null) {
                TopAppBar(
                    title = {
                        Text(
                            if (topLevel == Section.Home) "Vedant Invest & Insure" else topLevel.title,
                            maxLines = 1,
                        )
                    },
                    navigationIcon = {
                        if (!inBottomBar) {
                            IconButton(onClick = { go(Section.Home) }) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, "Back to Home") }
                        }
                    },
                    actions = {
                        if (topLevel == Section.Home) {
                            TextButton(onClick = { confirmSignOut = true }) {
                                Icon(Icons.AutoMirrored.Outlined.Logout, null)
                                Text("  Sign out")
                            }
                        }
                    },
                )
            }
        },
        bottomBar = {
            if (topLevel != null) {
                NavigationBar {
                    BOTTOM_SECTIONS.forEach { item ->
                        NavigationBarItem(
                            selected = item == topLevel,
                            onClick = { go(item) },
                            icon = {
                                if (item == Section.Tasks && unread > 0) {
                                    BadgedBox(badge = { androidx.compose.material3.Badge { Text("$unread") } }) { Icon(item.icon, null) }
                                } else Icon(item.icon, null)
                            },
                            label = { Text(if (item == Section.AddPolicy) "Add" else item.title, maxLines = 1) },
                        )
                    }
                }
            }
        },
    ) { padding ->
        AppNavHost(nav, user, padding, go)
    }

    if (confirmSignOut) {
        ConfirmDialog(
            title = "Sign out?",
            message = "You're signed in as ${user.displayName}.",
            confirmLabel = "Sign out",
            onConfirm = {
                confirmSignOut = false
                state.signOut()
            },
            onDismiss = { confirmSignOut = false },
        )
    }
}

private const val CREATE_POLICY_ROUTE = "policy/create?renew={renew}&lead={lead}"
private const val NEW_TASK_ROUTE = "task/new?policy={policy}&lead={lead}&folder={folder}&product={product}"

/** Every screen and how to reach it */
object Routes {
    fun policy(id: String) = "policy/view/$id"
    fun editPolicy(id: String) = "policy/edit/$id"
    fun renewPolicy(id: String) = "policy/create?renew=$id"
    fun policyFromLead(leadId: String) = "policy/create?lead=$leadId"
    fun lead(id: String) = "lead/view/$id"
    const val NEW_LEAD = "lead/new"
    fun editLead(id: String) = "lead/edit/$id"
    fun task(id: String) = "task/view/$id"
    fun newTask(policyId: String? = null, leadId: String? = null, folderId: String? = null, product: String? = null) =
        "task/new?policy=${policyId.orEmpty()}&lead=${leadId.orEmpty()}&folder=${folderId.orEmpty()}&product=${android.net.Uri.encode(product.orEmpty())}"
    const val STAY_IN_TOUCH = "touch"
    fun client(key: String) = "client/$key"
    fun folder(id: String) = "folder/$id"
}

@Composable
private fun AppNavHost(nav: NavHostController, user: AppUser, padding: PaddingValues, go: (Section) -> Unit) {
    val inner = Modifier.padding(padding)
    val back: () -> Unit = { nav.popBackStack() }
    NavHost(nav, startDestination = Section.Home.route) {
        composable(Section.Home.route) { HomeScreen(nav, user, go, inner) }
        composable(Section.Dashboard.route) { DashboardScreen(nav, inner) }
        composable(Section.Policies.route) { PoliciesScreen(nav, inner) }
        // Add Policy (bottom bar, Home or Policies)
        composable(Section.AddPolicy.route) {
            // Back returns to where Add was tapped
            val toPolicies: () -> Unit = { if (!nav.popBackStack()) go(Section.Home) }
            PolicyFormScreen(
                editId = null,
                renewId = null,
                leadId = null,
                onDone = { id -> nav.navigate(Routes.policy(id)) { popUpTo(Section.AddPolicy.route) { inclusive = true } } },
                onBack = toPolicies,
                modifier = inner,
            )
        }
        // A renewal (from Reminders or a policy) or a won lead's policy
        composable(
            CREATE_POLICY_ROUTE,
            arguments = listOf(
                navArgument("renew") { type = NavType.StringType; nullable = true; defaultValue = null },
                navArgument("lead") { type = NavType.StringType; nullable = true; defaultValue = null },
            ),
        ) { entry ->
            PolicyFormScreen(
                editId = null,
                renewId = entry.arguments?.getString("renew"),
                leadId = entry.arguments?.getString("lead"),
                onDone = { id -> nav.navigate(Routes.policy(id)) { popUpTo(CREATE_POLICY_ROUTE) { inclusive = true } } },
                onBack = back,
                modifier = inner,
            )
        }
        composable("policy/edit/{id}") { entry ->
            PolicyFormScreen(editId = entry.arguments?.getString("id"), renewId = null, leadId = null, onDone = { back() }, onBack = back, modifier = inner)
        }
        composable("policy/view/{id}") { entry -> PolicyDetailScreen(entry.arguments?.getString("id").orEmpty(), nav, inner) }
        composable(Section.Leads.route) { LeadsScreen(nav, inner) }
        composable(Routes.NEW_LEAD) { LeadFormScreen(null, onBack = back, modifier = inner) }
        composable("lead/edit/{id}") { entry -> LeadFormScreen(entry.arguments?.getString("id"), onBack = back, modifier = inner) }
        composable("lead/view/{id}") { entry -> LeadDetailScreen(entry.arguments?.getString("id").orEmpty(), nav, inner) }
        composable(Section.Tasks.route) { TasksScreen(nav, inner) }
        composable(
            NEW_TASK_ROUTE,
            arguments = listOf(
                navArgument("policy") { type = NavType.StringType; defaultValue = "" },
                navArgument("lead") { type = NavType.StringType; defaultValue = "" },
                navArgument("folder") { type = NavType.StringType; defaultValue = "" },
                navArgument("product") { type = NavType.StringType; defaultValue = "" },
            ),
        ) { entry ->
            TaskFormScreen(
                policyId = entry.arguments?.getString("policy").orEmpty().ifBlank { null },
                leadId = entry.arguments?.getString("lead").orEmpty().ifBlank { null },
                folderId = entry.arguments?.getString("folder").orEmpty().ifBlank { null },
                crossSellProduct = entry.arguments?.getString("product").orEmpty().ifBlank { null },
                onDone = { id -> nav.navigate(Routes.task(id)) { popUpTo(NEW_TASK_ROUTE) { inclusive = true } } },
                onBack = back,
                modifier = inner,
            )
        }
        composable("task/view/{id}") { entry -> TaskDetailScreen(entry.arguments?.getString("id").orEmpty(), nav, inner) }
        composable(Section.Reminders.route) { RemindersScreen(nav, inner) }
        composable(Section.StayInTouch.route) { com.vedantinvest.app.ui.screens.StayInTouchScreen(nav, inner) }
        composable("client/{key}") { entry -> com.vedantinvest.app.ui.screens.ClientContactScreen(entry.arguments?.getString("key").orEmpty(), nav, inner) }
        composable(Section.ClientFolders.route) { ClientFoldersScreen(nav, inner) }
        composable("folder/{id}") { entry -> ClientFolderScreen(entry.arguments?.getString("id").orEmpty(), nav, inner) }
        composable(Section.Claims.route) { ClaimsScreen(nav, inner) }
        composable(Section.Commission.route) { CommissionScreen(nav, inner) }
        composable(Section.Renewals.route) { if (user.isAdmin) RenewalTrackerScreen(nav, inner) }
        composable(Section.Lapsed.route) { LapsedScreen(inner) }
        composable(Section.ActivityLog.route) { ActivityLogScreen(inner) }
        composable(Section.Restore.route) { RestoreScreen(inner) }
        composable(Section.Support.route) { SupportScreen(inner) }
    }
}

/** A screen opened from another one: a back arrow and a title instead of the menu */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SubScreen(
    title: String,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    actions: @Composable androidx.compose.foundation.layout.RowScope.() -> Unit = {},
    content: @Composable (PaddingValues) -> Unit,
) {
    Scaffold(
        modifier = modifier,
        topBar = {
            TopAppBar(
                title = { Text(title, maxLines = 1) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Outlined.ArrowBack, "Back")
                    }
                },
                actions = actions,
                windowInsets = androidx.compose.foundation.layout.WindowInsets(0),
            )
        },
        contentWindowInsets = androidx.compose.foundation.layout.WindowInsets(0),
        content = content,
    )
}

@Composable
fun ScreenRow(content: @Composable androidx.compose.foundation.layout.RowScope.() -> Unit) =
    Row(verticalAlignment = Alignment.CenterVertically, content = content)
