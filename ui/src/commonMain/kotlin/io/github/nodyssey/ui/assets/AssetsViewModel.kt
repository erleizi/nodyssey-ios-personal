package io.github.nodyssey.ui.assets

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import io.github.nodyssey.core.LevelProgress
import io.github.nodyssey.core.LevelSpan
import io.github.nodyssey.data.AssetsRepository
import io.github.nodyssey.data.AttendanceBoardEntry
import io.github.nodyssey.data.AttendanceMode
import io.github.nodyssey.data.DailyQuota
import io.github.nodyssey.data.GrowthSnapshot
import io.github.nodyssey.data.attendance.AttendanceOutcome
import io.github.nodyssey.data.attendance.AttendanceOwner
import io.github.nodyssey.data.attendance.AttendanceRepository
import io.github.nodyssey.data.attendance.AttendanceStatus
import io.github.nodyssey.data.session.SessionRepository
import io.github.nodyssey.di.AppContainer
import io.github.nodyssey.ui.postlist.toSiteError
import io.github.plaza.core.net.SiteError
import io.github.plaza.core.runCatchingExceptCancellation
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class AssetsUiState(
    val isLoading: Boolean = true,
    val error: SiteError? = null,
    /** The signed-in account, so the attendance board can mark its own row. */
    val uid: Long? = null,
    val level: Int? = null,
    val chickenCount: Int? = null,
    val starCount: Int? = null,
    /** The current level's span — the level bar's zero is its floor, not the account's. */
    val levelSpan: LevelSpan? = null,
    val postQuota: DailyQuota = DailyQuota(null, null),
    val commentQuota: DailyQuota = DailyQuota(null, null),
    val attendanceQuota: DailyQuota = DailyQuota(null, null),
    val feedingQuota: DailyQuota = DailyQuota(null, null),
    val isSigningIn: Boolean = false,
    /** True when today's board contains the signed-in account or a sign-in just succeeded. */
    val attendanceGain: Int? = null,
    val attendanceOutcome: AttendanceOutcome? = null,
    val generation: Int = -1,
    val hasSignedInToday: Boolean = false,
    /** True while the mode chooser (随机 / 固定 5 个) is on screen. */
    val choosingAttendanceMode: Boolean = false,
    val boardOpen: Boolean = false,
    val isLoadingBoard: Boolean = false,
    val board: List<AttendanceBoardEntry> = emptyList(),
    val boardError: SiteError? = null,
) {
    val owner: AttendanceOwner? get() = uid?.let { AttendanceOwner(it, generation) }
    val hasData: Boolean get() = chickenCount != null || starCount != null || level != null

    /** Where the balance sits in its level; null until both are known. */
    val levelProgress: LevelProgress?
        get() = LevelProgress.of(chickenCount, levelSpan)
}

/**
 * State holder for 账户与成长.
 *
 * Levelling on NodeSeek is chicken-based — the progress bar *is* the chicken count — so this screen has
 * no separate growth number to fetch. Today's four allowances do come from the site, but a failed
 * allowance lookup is not a failed screen: the UiState carries those as unknown rather than as zero.
 */
class AssetsViewModel(
    private val repository: AssetsRepository,
    private val attendance: AttendanceRepository,
    private val session: SessionRepository,
) : ViewModel() {
    private val _uiState = MutableStateFlow(AssetsUiState())
    val uiState: StateFlow<AssetsUiState> = _uiState.asStateFlow()
    private var loadJob: Job? = null
    private var signInJob: Job? = null
    private var boardJob: Job? = null
    private var chooserOwner: AttendanceOwner? = null

    init {
        session.state.onEach { stamp ->
            listOf(loadJob, signInJob, boardJob).forEach { it?.cancel() }
            chooserOwner = null
            _uiState.value = AssetsUiState(generation = stamp.generation, isLoading = stamp.isSignedIn, error = if (stamp.isSignedIn) null else SiteError.LoginRequired)
            if (stamp.isSignedIn) refresh()
        }.launchIn(viewModelScope)
        attendance.status.filterNotNull().onEach(::applyReceipt).launchIn(viewModelScope)
    }

    private fun applyReceipt(receipt: AttendanceStatus) {
        if (!attendance.isCurrent(receipt)) return
        _uiState.update { state ->
            if (state.owner != receipt.owner) {
                state
            } else {
                state.copy(
                    hasSignedInToday = receipt.hasSignedIn,
                    attendanceGain = receipt.answer.gain,
                    attendanceOutcome = receipt.answer.outcome,
                )
            }
        }
    }

    fun refresh() {
        val stamp = session.state.value.takeIf { it.isSignedIn } ?: return
        loadJob?.cancel()
        loadJob = viewModelScope.launch {
            _uiState.update { state ->
                val receipt = attendance.status.value?.takeIf { it.owner == state.owner && attendance.isCurrent(it) }
                state.copy(isLoading = true, error = null, hasSignedInToday = receipt?.hasSignedIn == true, attendanceGain = receipt?.answer?.gain, attendanceOutcome = receipt?.answer?.outcome)
            }
            runCatchingExceptCancellation { repository.growth() }.onSuccess { snapshot ->
                if (session.state.value != stamp) return@onSuccess
                _uiState.update { current ->
                    val base = if (current.uid == snapshot.uid) current else AssetsUiState(generation = stamp.generation)
                    base.withGrowth(snapshot)
                }
                attendance.status.value?.let(::applyReceipt)
            }.onFailure { throwable ->
                if (session.state.value == stamp) _uiState.update { it.copy(isLoading = false, error = throwable.toSiteError()) }
            }
        }
    }

    fun requestAttendance() {
        chooserOwner = uiState.value.owner ?: return
        _uiState.update { it.copy(choosingAttendanceMode = true) }
    }

    fun dismissAttendanceChooser() {
        chooserOwner = null
        _uiState.update { it.copy(choosingAttendanceMode = false) }
    }

    fun confirmAttendance(mode: AttendanceMode) {
        val owner = chooserOwner ?: return
        dismissAttendanceChooser()
        if (uiState.value.owner == owner) submit(owner.generation, owner.uid, mode)
    }

    /** The explicit launcher shortcut can arrive before the profile. The domain resolves self fresh. */
    fun signInForToday(mode: AttendanceMode) {
        val generation = attendance.activeGeneration() ?: return
        submit(generation, uiState.value.takeIf { it.generation == generation }?.uid, mode)
    }

    private fun submit(generation: Int, uid: Long?, mode: AttendanceMode) {
        if (signInJob?.isActive == true) return
        val current = { session.state.value.isSignedIn && session.state.value.generation == generation && (uid == null || uiState.value.uid == uid) }
        signInJob = viewModelScope.launch {
            if (!current()) return@launch
            _uiState.update { it.copy(isSigningIn = true) }
            try {
                runCatchingExceptCancellation { attendance.manual(generation, uid, mode) }.onSuccess { result ->
                    if (result != null && current() && attendance.isCurrent(result)) {
                        applyReceipt(result)
                        if (result.hasSignedIn) refresh()
                    }
                }.onFailure { error -> if (current()) _uiState.update { it.copy(error = error.toSiteError()) } }
            } finally {
                if (current()) _uiState.update { it.copy(isSigningIn = false) }
            }
        }
    }

    fun dismissError() {
        _uiState.update { it.copy(error = null) }
    }

    fun openBoard() {
        _uiState.update { it.copy(boardOpen = true) }
        if (_uiState.value.board.isEmpty()) loadBoard()
    }

    fun dismissBoard() = _uiState.update { it.copy(boardOpen = false) }

    fun loadBoard() {
        boardJob?.cancel()
        boardJob = viewModelScope.launch {
            _uiState.update { it.copy(isLoadingBoard = true, boardError = null) }
            runCatchingExceptCancellation { repository.attendanceBoard() }
                .onSuccess { entries ->
                    _uiState.update { it.copy(isLoadingBoard = false, board = entries) }
                }.onFailure { throwable ->
                    _uiState.update {
                        it.copy(isLoadingBoard = false, boardError = throwable.toSiteError())
                    }
                }
        }
    }

    private fun AssetsUiState.withGrowth(snapshot: GrowthSnapshot): AssetsUiState =
        copy(
            isLoading = false,
            error = null,
            uid = snapshot.uid,
            level = snapshot.level,
            chickenCount = snapshot.chickenCount,
            starCount = snapshot.starCount,
            levelSpan = snapshot.levelSpan,
            postQuota = snapshot.postQuota,
            commentQuota = snapshot.commentQuota,
            attendanceQuota = snapshot.attendanceQuota,
            feedingQuota = snapshot.feedingQuota,
        )

    companion object {
        fun factory(container: AppContainer): ViewModelProvider.Factory =
            viewModelFactory {
                initializer { AssetsViewModel(container.assetsRepository, container.attendanceRepository, container.sessionRepository) }
            }
    }
}
