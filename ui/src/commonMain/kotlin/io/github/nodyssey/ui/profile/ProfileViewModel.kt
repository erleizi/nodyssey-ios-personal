package io.github.nodyssey.ui.profile

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import io.github.nodyssey.core.LevelProgress
import io.github.nodyssey.core.NodeSeekSite
import io.github.nodyssey.data.AssetsRepository
import io.github.nodyssey.data.AttendanceBoardEntry
import io.github.nodyssey.data.AttendanceMode
import io.github.nodyssey.data.ProfileRepository
import io.github.nodyssey.data.UserProfile
import io.github.nodyssey.data.attendance.AttendanceOutcome
import io.github.nodyssey.data.attendance.AttendanceOwner
import io.github.nodyssey.data.attendance.AttendanceRepository
import io.github.nodyssey.data.attendance.AttendanceStatus
import io.github.nodyssey.data.session.SessionRepository
import io.github.nodyssey.data.session.SessionState
import io.github.nodyssey.di.AppContainer
import io.github.nodyssey.ui.postlist.toSiteError
import io.github.plaza.core.net.SiteError
import io.github.plaza.core.runCatchingExceptCancellation
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.distinctUntilChangedBy
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * State holder for "我的".
 *
 * It derives its state from [SessionRepository] rather than keeping a flag of its own, so signing out
 * from here and signing in through the WebView cannot disagree about which one happened last.
 */
/*
 * No `signOut` here any more. Board n1 replaced the menu this screen used to end with — 退出登录
 * included — with the grid, and the one button that signs out now lives on 账号设置, one tile away.
 * Two entry points into [AccountSignOut] was one more than the screen needed.
 */
class ProfileViewModel(
    private val session: SessionRepository,
    private val profileRepository: ProfileRepository,
    private val assetsRepository: AssetsRepository,
    private val attendance: AttendanceRepository,
) : ViewModel() {
    private var loadJob: Job? = null
    private var profileJob: Job? = null
    private var attendanceJob: Job? = null
    private var attendanceBoardJob: Job? = null
    private var signInJob: Job? = null
    private var modeJob: Job? = null
    private var chooserOwner: AttendanceOwner? = null
    private var boundOwner: AttendanceOwner? = null
    private val _uiState = MutableStateFlow(ProfileUiState(isSignedIn = session.state.value.isSignedIn, isLoading = session.state.value.isSignedIn))
    val uiState: StateFlow<ProfileUiState> = _uiState.asStateFlow()

    init {
        attendance.status.filterNotNull().onEach(::applyAttendanceStatus).launchIn(viewModelScope)
        session.state.distinctUntilChangedBy { it.generation }.onEach { stamp ->
            listOf(loadJob, profileJob, attendanceJob, attendanceBoardJob, signInJob, modeJob).forEach { it?.cancel() }
            boundOwner = null
            chooserOwner = null
            _uiState.value = ProfileUiState(isSignedIn = stamp.isSignedIn, isLoading = stamp.isSignedIn, generation = stamp.generation)
            if (stamp.isSignedIn) {
                profileJob = profileRepository.observeProfile(stamp.fingerprint).filterNotNull().onEach { install(it, stamp) }.launchIn(viewModelScope)
                refresh()
            }
        }.launchIn(viewModelScope)
    }

    private fun install(profile: UserProfile, stamp: SessionState) {
        if (session.state.value != stamp) return
        val owner = AttendanceOwner(profile.uid, stamp.generation)
        _uiState.update { current ->
            val base = if (owner == current.owner) current else ProfileUiState(isSignedIn = true, isLoading = current.isLoading, generation = stamp.generation)
            base.withProfile(profile)
        }
        if (boundOwner != owner) {
            boundOwner = owner
            chooserOwner = null
            modeJob?.cancel()
            if (attendance.supportsAutomatic) {
                modeJob = attendance.mode(owner.uid).catch { /* Unreadable consent stays unavailable. */ }.onEach { mode ->
                    updateOwner(owner) { it.copy(autoAvailable = true, autoMode = mode) }
                }.launchIn(viewModelScope)
            }
            refreshAttendance()
        }
    }

    private fun updateOwner(owner: AttendanceOwner, transform: (ProfileUiState) -> ProfileUiState) {
        _uiState.update { if (it.owner == owner && session.state.value.generation == owner.generation) transform(it) else it }
    }

    fun refresh() {
        val stamp = session.state.value.takeIf { it.isSignedIn } ?: return
        loadJob?.cancel()
        loadJob = viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, error = null) }
            runCatchingExceptCancellation {
                profileRepository.refreshProfile(stamp.fingerprint)
                profileRepository.observeProfile(stamp.fingerprint).filterNotNull().first()
            }.onSuccess { profile ->
                install(profile, stamp)
                if (session.state.value == stamp) _uiState.update { it.copy(isLoading = false) }
            }.onFailure { error ->
                if (session.state.value == stamp) _uiState.update { it.copy(isLoading = false, error = error.toSiteError()) }
            }
        }
    }

    /** Returning to this tab only reads a receipt. Automatic writes are triggered by UIKit. */
    fun refreshAttendance() {
        val owner = uiState.value.owner ?: return
        attendanceJob?.cancel()
        val cached = attendance.status.value?.takeIf { it.owner == owner && attendance.isCurrent(it) }
        if (cached != null) {
            applyAttendanceStatus(cached)
        } else {
            updateOwner(owner) {
                it.copy(attendanceKnown = false, hasSignedInToday = false, attendanceGain = null, attendanceOutcome = null)
            }
        }
        attendanceJob = viewModelScope.launch {
            updateOwner(owner) { it.copy(isCheckingAttendance = true) }
            val result = runCatchingExceptCancellation { attendance.check(owner) }.getOrNull()
            if (result != null) {
                applyAttendanceStatus(result)
            } else {
                updateOwner(owner) {
                    it.copy(isCheckingAttendance = false, attendanceOutcome = AttendanceOutcome.UNKNOWN, hasSignedInToday = false, attendanceGain = null)
                }
            }
        }
    }

    private fun applyAttendanceStatus(status: AttendanceStatus) {
        if (!attendance.isCurrent(status)) return
        updateOwner(status.owner) {
            it.copy(isCheckingAttendance = false, attendanceKnown = true, hasSignedInToday = status.hasSignedIn, attendanceGain = status.answer.gain, attendanceOutcome = status.answer.outcome)
        }
    }

    fun setAutoMode(owner: AttendanceOwner, mode: AttendanceMode?) {
        if (uiState.value.owner != owner) return
        viewModelScope.launch {
            runCatchingExceptCancellation { attendance.setMode(owner, mode) }.onFailure { error ->
                updateOwner(owner) { it.copy(attendanceFailure = error.toSiteError()) }
            }
        }
    }

    fun requestAttendance() {
        val owner = uiState.value.owner ?: return
        chooserOwner = owner
        updateOwner(owner) { it.copy(choosingAttendanceMode = true) }
    }

    fun dismissAttendanceChooser() {
        chooserOwner = null
        _uiState.update { it.copy(choosingAttendanceMode = false) }
    }

    fun signInForToday(mode: AttendanceMode) {
        val owner = chooserOwner ?: return
        dismissAttendanceChooser()
        if (owner != uiState.value.owner || signInJob?.isActive == true) return
        signInJob = viewModelScope.launch {
            updateOwner(owner) { it.copy(isSigningIn = true) }
            try {
                runCatchingExceptCancellation { attendance.manual(owner.generation, owner.uid, mode) }.onSuccess { result ->
                    if (result != null && attendance.isCurrent(result)) {
                        applyAttendanceStatus(result)
                        if (result.hasSignedIn) refresh()
                    }
                }.onFailure { error -> updateOwner(owner) { it.copy(attendanceFailure = error.toSiteError()) } }
            } finally {
                updateOwner(owner) { it.copy(isSigningIn = false) }
            }
        }
    }

    /** Clears the sign-in failure once its snackbar has been shown. */
    fun attendanceFailureShown() {
        _uiState.update { it.copy(attendanceFailure = null) }
    }

    fun openAttendanceBoard() {
        _uiState.update { it.copy(boardOpen = true) }
        if (_uiState.value.board.isEmpty()) loadAttendanceBoard()
    }

    fun dismissAttendanceBoard() {
        _uiState.update { it.copy(boardOpen = false) }
    }

    fun loadAttendanceBoard() {
        attendanceBoardJob?.cancel()
        attendanceBoardJob =
            viewModelScope.launch {
                _uiState.update { it.copy(isLoadingBoard = true, boardError = null) }
                runCatchingExceptCancellation { assetsRepository.attendanceBoard() }
                    .onSuccess { entries ->
                        _uiState.update {
                            it.copy(
                                isLoadingBoard = false,
                                board = entries,
                            )
                        }
                    }.onFailure { throwable ->
                        _uiState.update {
                            it.copy(
                                isLoadingBoard = false,
                                boardError = throwable.toSiteError(),
                            )
                        }
                    }
            }
    }

    companion object {
        fun factory(container: AppContainer): ViewModelProvider.Factory =
            viewModelFactory {
                initializer {
                    ProfileViewModel(
                        session = container.sessionRepository,
                        profileRepository = container.profileRepository,
                        assetsRepository = container.assetsRepository,
                        attendance = container.attendanceRepository,
                    )
                }
            }
    }
}

private fun ProfileUiState.withProfile(profile: UserProfile): ProfileUiState {
    // Year and month travel as numbers and the screen owns the wording — the one label this used
    // to format here was the only user-visible copy a ViewModel in this module built by hand.
    val match = profile.createdAt?.let(REGISTERED_YEAR_MONTH::find)
    val year = match?.groupValues?.get(1)?.toIntOrNull()
    val month = match?.groupValues?.get(2)?.toIntOrNull()
    val complete = year != null && month != null
    return copy(
        isSignedIn = true,
        uid = profile.uid,
        displayName = profile.name,
        avatarUrl = profile.avatarUrl,
        level = profile.rank?.let { "Lv $it" },
        rank = profile.rank,
        registeredYear = if (complete) year else null,
        registeredMonth = if (complete) month else null,
        chickenCount = profile.chickenCount,
        starCount = profile.starCount,
    )
}

data class ProfileUiState(
    val isSignedIn: Boolean = false,
    val isLoading: Boolean = false,
    val error: SiteError? = null,
    val uid: Long? = null,
    val displayName: String = "",
    val avatarUrl: String? = null,
    val level: String? = null,
    /** The number behind [level], which the level bar on the account card is drawn from. */
    val rank: Int? = null,
    /** Both set or both null: a year without its month is not worth half a label. */
    val registeredYear: Int? = null,
    val registeredMonth: Int? = null,
    val chickenCount: Int? = null,
    val starCount: Int? = null,
    val generation: Int = -1,
    val attendanceOutcome: AttendanceOutcome? = null,
    val autoAvailable: Boolean = false,
    val autoMode: AttendanceMode? = null,
    val isCheckingAttendance: Boolean = false,
    /** Whether today's receipt has been read at least once; a re-check never un-answers it. */
    val attendanceKnown: Boolean = false,
    val hasSignedInToday: Boolean = false,
    val attendanceGain: Int? = null,
    /** True while the 随机 / 固定 5 个 chooser is on screen. */
    val choosingAttendanceMode: Boolean = false,
    val isSigningIn: Boolean = false,
    val attendanceFailure: SiteError? = null,
    val boardOpen: Boolean = false,
    val isLoadingBoard: Boolean = false,
    val board: List<AttendanceBoardEntry> = emptyList(),
    val boardError: SiteError? = null,
) {
    val owner: AttendanceOwner? get() = uid?.let { AttendanceOwner(it, generation) }
    val hasProfile: Boolean
        get() = uid != null && displayName.isNotBlank()

    /**
     * Whether the sign-in button has nothing to show yet.
     *
     * Only this may put the button into its spinner: a check running over an answer we already have
     * is a background refresh, and regressing 已签到 to 检查中… on every visit was the bug.
     */
    val isAttendanceUnknown: Boolean
        get() = isCheckingAttendance && !attendanceKnown

    /**
     * Where the chicken count sits in its level — the site's own span, see
     * [NodeSeekSite.levelChickenSpan], and the same one 账户与成长 draws.
     */
    val levelProgress: LevelProgress?
        get() = LevelProgress.of(chickenCount, rank?.let(NodeSeekSite::levelChickenSpan))
}

private val REGISTERED_YEAR_MONTH = Regex("""^(\d{4})-(\d{2})""")
