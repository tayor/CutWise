package app.cutwise.android.feature.projects

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import app.cutwise.android.core.database.CutWiseRepository
import app.cutwise.android.core.database.ProjectSummaryItem
import app.cutwise.android.core.database.StarterTemplate
import app.cutwise.android.core.model.Project
import app.cutwise.android.core.preferences.WorkshopPreferencesRepository
import app.cutwise.android.core.preferences.WorkshopSettings
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class ProjectsUiState(
    val projects: List<ProjectSummaryItem> = emptyList(),
    val searchQuery: String = "",
    val showArchived: Boolean = false,
    val message: String? = null
)

class ProjectsViewModel(
    private val repository: CutWiseRepository,
    private val preferences: WorkshopPreferencesRepository
) : ViewModel() {

    private val searchQuery = MutableStateFlow("")
    private val showArchived = MutableStateFlow(false)
    private val statusMessage = MutableStateFlow<String?>(null)

    val uiState: StateFlow<ProjectsUiState> = combine(
        repository.projectSummaries,
        searchQuery,
        showArchived,
        statusMessage
    ) { all, query, archived, msg ->
        val filtered = all.filter { item ->
            item.project.isArchived == archived &&
                (query.isBlank() ||
                    item.project.name.contains(query, ignoreCase = true) ||
                    item.project.notes.contains(query, ignoreCase = true))
        }
        ProjectsUiState(
            projects = filtered,
            searchQuery = query,
            showArchived = archived,
            message = msg
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), ProjectsUiState())

    fun onSearchChanged(query: String) {
        searchQuery.value = query
    }

    fun onToggleShowArchived(archived: Boolean) {
        showArchived.value = archived
    }

    fun clearMessage() {
        statusMessage.value = null
    }

    fun createProject(
        name: String,
        notes: String,
        template: StarterTemplate,
        onCreated: (Long) -> Unit
    ) {
        viewModelScope.launch {
            val settings: WorkshopSettings = preferences.settingsFlow.first()
            val id = repository.createProject(name, notes, template, settings, isQuickCalc = false)
            onCreated(id)
        }
    }

    fun createQuickCalc(onCreated: (Long) -> Unit) {
        viewModelScope.launch {
            val settings: WorkshopSettings = preferences.settingsFlow.first()
            val id = repository.createProject(
                name = "Quick Calc",
                notes = "Scratchpad calculation",
                template = StarterTemplate.BLANK_2D,
                settings = settings,
                isQuickCalc = true
            )
            onCreated(id)
        }
    }

    fun duplicateProject(projectId: Long) {
        viewModelScope.launch {
            repository.duplicateProject(projectId)
            statusMessage.value = "Project duplicated"
        }
    }

    fun toggleArchive(project: Project) {
        viewModelScope.launch {
            repository.toggleArchiveProject(project)
            statusMessage.value = if (project.isArchived) "Restored to active projects" else "Moved to archive"
        }
    }

    fun deleteProject(projectId: Long) {
        viewModelScope.launch {
            repository.deleteProject(projectId)
            statusMessage.value = "Project deleted"
        }
    }

    fun importBackupJson(json: String) {
        viewModelScope.launch {
            runCatching { repository.importBackupJson(json) }
                .onSuccess { (pCount, oCount) ->
                    statusMessage.value = "Imported $pCount project(s) and $oCount offcut(s)"
                }
                .onFailure {
                    statusMessage.value = "Import failed: ${it.message ?: "Invalid JSON"}"
                }
        }
    }

    class Factory(
        private val repository: CutWiseRepository,
        private val preferences: WorkshopPreferencesRepository
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T =
            ProjectsViewModel(repository, preferences) as T
    }
}
