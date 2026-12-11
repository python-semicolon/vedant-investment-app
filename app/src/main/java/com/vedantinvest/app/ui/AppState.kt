package com.vedantinvest.app.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.vedantinvest.app.data.AppUser
import com.vedantinvest.app.data.AuthRepository
import com.vedantinvest.app.data.ClientFolder
import com.vedantinvest.app.data.FolderRepository
import com.vedantinvest.app.data.LapsedPolicy
import com.vedantinvest.app.data.Lead
import com.vedantinvest.app.data.LeadRepository
import com.vedantinvest.app.data.Policy
import com.vedantinvest.app.data.PolicyRepository
import com.vedantinvest.app.data.Task
import com.vedantinvest.app.data.TaskRepository
import com.vedantinvest.app.data.UserRepository
import com.vedantinvest.app.domain.isUpcomingRepeat
import com.vedantinvest.app.domain.today
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flow
import java.time.LocalDate
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/** A list loaded live from the database */
data class Live<T>(val items: List<T> = emptyList(), val loading: Boolean = true, val error: String? = null)

/**
 * The signed-in staff member and the live lists every screen shares (policies, leads, tasks,
 * client folders, lapsed policies), started on sign-in and stopped on sign-out.
 */
class AppState : ViewModel() {
    private val _user = MutableStateFlow<AppUser?>(null)
    val user: StateFlow<AppUser?> = _user.asStateFlow()

    private val _restoring = MutableStateFlow(true)
    val restoring: StateFlow<Boolean> = _restoring.asStateFlow()

    val policies = MutableStateFlow(Live<Policy>())
    val leads = MutableStateFlow(Live<Lead>())
    /**
     * The tasks to show everywhere: recurring tasks more than 3 days away are left out (each
     * appears 3 days before its date), as on the website's useTasks. [allTasks] has them too,
     * for "Upcoming repeats" and for opening any task.
     */
    val tasks = MutableStateFlow(Live<Task>())
    val allTasks = MutableStateFlow(Live<Task>())
    val folders = MutableStateFlow(Live<ClientFolder>())
    val lapsed = MutableStateFlow(Live<LapsedPolicy>())
    /** Stay in Touch records, one per client that has been contacted */
    val clientContacts = MutableStateFlow(Live<com.vedantinvest.app.data.ClientContact>())
    val members = MutableStateFlow<List<AppUser>>(emptyList())

    private val jobs = mutableListOf<Job>()

    init {
        viewModelScope.launch {
            AuthRepository.restoreSession()?.let(::signedIn)
            _restoring.value = false
        }
    }

    private fun <T> follow(flow: Flow<Result<List<T>>>, target: MutableStateFlow<Live<T>>, what: String) {
        target.value = Live()
        jobs += viewModelScope.launch {
            flow.collect { result ->
                target.value = result.fold(
                    onSuccess = { Live(it, loading = false) },
                    onFailure = { Live(target.value.items, loading = false, error = "Couldn't load $what. ${it.message.orEmpty()}") },
                )
            }
        }
    }

    fun signedIn(user: AppUser) {
        stop()
        _user.value = user
        follow(PolicyRepository.listen(), policies, "policies")
        follow(LeadRepository.listen(), leads, "leads")
        follow(TaskRepository.listen(user.userId), allTasks, "tasks")
        tasks.value = Live()
        jobs += viewModelScope.launch {
            // Re-checked as the day changes, so a repeat appears on its day without a restart
            combine(allTasks, currentDay()) { live, day -> live.copy(items = live.items.filterNot { isUpcomingRepeat(it, day) }) }
                .collect { tasks.value = it }
        }
        follow(FolderRepository.listen(), folders, "client folders")
        follow(PolicyRepository.listenLapsed(), lapsed, "lapsed policies")
        follow(com.vedantinvest.app.data.ClientContactRepository.listen(), clientContacts, "client contacts")
        jobs += viewModelScope.launch { members.value = runCatching { UserRepository.activeUsers() }.getOrDefault(emptyList()) }
    }

    fun signOut() {
        stop()
        AuthRepository.signOut()
        UserRepository.clear()
        _user.value = null
        policies.value = Live()
        leads.value = Live()
        tasks.value = Live()
        allTasks.value = Live()
        folders.value = Live()
        lapsed.value = Live()
        clientContacts.value = Live()
        members.value = emptyList()
    }

    /** Today's date, checked every few minutes */
    private fun currentDay(): Flow<LocalDate> = flow {
        while (true) {
            emit(today())
            delay(5 * 60 * 1000L)
        }
    }.distinctUntilChanged()

    private fun stop() {
        jobs.forEach { it.cancel() }
        jobs.clear()
    }
}
