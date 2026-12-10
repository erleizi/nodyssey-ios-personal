package io.github.nodyssey.ui.profile

import io.github.nodyssey.core.NodeSeekSite
import io.github.nodyssey.data.AssetsRepository
import io.github.nodyssey.data.AttendanceBoardEntry
import io.github.nodyssey.data.AttendanceMode
import io.github.nodyssey.data.GrowthSnapshot
import io.github.nodyssey.data.ProfileRepository
import io.github.nodyssey.data.UserProfile
import io.github.nodyssey.data.attendance.AttendanceAnswer
import io.github.nodyssey.data.attendance.AttendanceOutcome
import io.github.nodyssey.data.attendance.AttendanceOwner
import io.github.nodyssey.data.attendance.AttendanceRepository
import io.github.nodyssey.data.attendance.AttendanceStatus
import io.github.nodyssey.data.session.FakeSessionCookieStore
import io.github.nodyssey.data.session.SessionRepository
import io.github.plaza.core.net.SessionCookies
import io.github.plaza.core.net.SiteError
import io.github.plaza.core.net.SiteException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlinx.datetime.LocalDate
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class ProfileViewModelTest {
    private val dispatcher = StandardTestDispatcher()
    private val cookies = FakeSessionCookieStore()

    @Before
    fun setUp() {
        Dispatchers.setMain(dispatcher)
        cookies.setCookie(NodeSeekSite.BASE_URL, "session=test")
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun `keeps a typed error when profile loading fails`() =
        runTest(dispatcher) {
            val viewModel =
                ProfileViewModel(
                    session = SessionRepository(SessionCookies(NodeSeekSite.CONFIG, cookies)),
                    profileRepository =
                    FakeProfileRepository(
                        error = SiteException(SiteError.Network),
                    ),
                    assetsRepository = FakeAssetsRepository(),
                    attendance = FakeAssetsRepository(),
                )

            advanceUntilIdle()

            assertEquals(SiteError.Network, viewModel.uiState.value.error)
            assertFalse(viewModel.uiState.value.isLoading)
        }

    @Test
    fun `shows the persisted profile while its refresh is still running`() =
        runTest(dispatcher) {
            val gate = CompletableDeferred<Unit>()
            val cached =
                UserProfile(
                    uid = 31037,
                    name = "缓存名字",
                    avatarUrl = "https://www.nodeseek.com/avatar/31037.png",
                    chickenCount = 292,
                )
            val fresh = cached.copy(name = "网络新名字", chickenCount = 305)
            val viewModel =
                ProfileViewModel(
                    session = SessionRepository(SessionCookies(NodeSeekSite.CONFIG, cookies)),
                    profileRepository =
                    FakeProfileRepository(
                        profile = fresh,
                        cachedProfile = cached,
                        refreshGate = gate,
                    ),
                    assetsRepository = FakeAssetsRepository(),
                    attendance = FakeAssetsRepository(),
                )

            runCurrent()

            assertEquals("缓存名字", viewModel.uiState.value.displayName)
            assertEquals(292, viewModel.uiState.value.chickenCount)
            assertEquals(true, viewModel.uiState.value.hasProfile)

            gate.complete(Unit)
            advanceUntilIdle()

            assertEquals("网络新名字", viewModel.uiState.value.displayName)
            assertEquals(305, viewModel.uiState.value.chickenCount)
            assertFalse(viewModel.uiState.value.isLoading)
        }

    @Test
    fun `keeps today's receipt on screen while a re-check runs`() =
        runTest(dispatcher) {
            val assets = FakeAssetsRepository(gain = 7)
            val viewModel =
                ProfileViewModel(
                    session = SessionRepository(SessionCookies(NodeSeekSite.CONFIG, cookies)),
                    profileRepository =
                    FakeProfileRepository(
                        UserProfile(
                            uid = 31037,
                            name = "缭雾",
                            avatarUrl = "https://www.nodeseek.com/avatar/31037.png",
                        ),
                    ),
                    assetsRepository = assets,
                    attendance = assets,
                )
            advanceUntilIdle()

            // What returning to the foreground does. The button must not fall back to 检查中… — the
            // answer it is already showing stays true until the ledger says otherwise.
            viewModel.refreshAttendance()
            runCurrent()

            assertFalse(viewModel.uiState.value.isAttendanceUnknown)
            assertEquals(true, viewModel.uiState.value.hasSignedInToday)
            assertEquals(7, viewModel.uiState.value.attendanceGain)

            advanceUntilIdle()

            assertFalse(viewModel.uiState.value.isAttendanceUnknown)
            assertEquals(7, viewModel.uiState.value.attendanceGain)
        }

    @Test
    fun `signs in for the day from the profile state without navigation`() =
        runTest(dispatcher) {
            val assets =
                FakeAssetsRepository(signInResult = AttendanceAnswer(AttendanceOutcome.SIGNED, 6))
            val viewModel =
                ProfileViewModel(
                    session = SessionRepository(SessionCookies(NodeSeekSite.CONFIG, cookies)),
                    profileRepository =
                    FakeProfileRepository(
                        UserProfile(
                            uid = 31037,
                            name = "缭雾",
                            avatarUrl = "https://www.nodeseek.com/avatar/31037.png",
                        ),
                    ),
                    assetsRepository = assets,
                    attendance = assets,
                )
            advanceUntilIdle()

            viewModel.requestAttendance()
            assertEquals(true, viewModel.uiState.value.choosingAttendanceMode)

            viewModel.signInForToday(AttendanceMode.FIXED_FIVE)
            advanceUntilIdle()

            assertEquals(AttendanceMode.FIXED_FIVE, assets.signedInMode)
            assertFalse(viewModel.uiState.value.choosingAttendanceMode)
            assertFalse(viewModel.uiState.value.isSigningIn)
            assertEquals(true, viewModel.uiState.value.hasSignedInToday)
            assertEquals(6, viewModel.uiState.value.attendanceGain)
            assertEquals(AttendanceOutcome.SIGNED, viewModel.uiState.value.attendanceOutcome)
        }
}

private class FakeAssetsRepository(
    private val gain: Int? = null,
    private val signInResult: AttendanceAnswer? = null,
) : AssetsRepository,
    AttendanceRepository {
    override val status = MutableStateFlow<AttendanceStatus?>(null)
    var signedInMode: AttendanceMode? = null
        private set

    override val supportsAutomatic = false
    override fun activeGeneration() = 0
    override fun isCurrent(status: AttendanceStatus) = status.owner.generation == 0
    override fun mode(uid: Long) = MutableStateFlow<AttendanceMode?>(null)
    override suspend fun setMode(owner: AttendanceOwner, mode: AttendanceMode?) = false
    override fun foreground(active: Boolean, scope: kotlinx.coroutines.CoroutineScope) = Unit
    override suspend fun growth(): GrowthSnapshot = error("Not used")

    override suspend fun check(owner: AttendanceOwner): AttendanceStatus = AttendanceStatus(
        owner,
        TODAY,
        if (gain != null) AttendanceAnswer(AttendanceOutcome.SIGNED, gain) else AttendanceAnswer(AttendanceOutcome.UNSIGNED),
    ).also { status.value = it }

    override suspend fun manual(generation: Int, uid: Long?, mode: AttendanceMode): AttendanceStatus {
        signedInMode = mode
        return AttendanceStatus(AttendanceOwner(requireNotNull(uid), generation), TODAY, requireNotNull(signInResult)).also { status.value = it }
    }

    override suspend fun attendanceBoard(page: Int): List<AttendanceBoardEntry> = error("Not used")

    private companion object {
        val TODAY: LocalDate = LocalDate(2026, 8, 2)
    }
}

private class FakeProfileRepository(
    private val profile: UserProfile? = null,
    cachedProfile: UserProfile? = null,
    private val error: Throwable? = null,
    private val refreshGate: CompletableDeferred<Unit>? = null,
) : ProfileRepository {
    private val stored = MutableStateFlow(cachedProfile)

    override fun observeProfile(sessionFingerprint: Int): Flow<UserProfile?> = stored

    override suspend fun refreshProfile(sessionFingerprint: Int) {
        refreshGate?.await()
        error?.let { throw it }
        stored.value = requireNotNull(profile)
    }

    override suspend fun profile(refresh: Boolean): UserProfile {
        error?.let { throw it }
        return requireNotNull(profile)
    }

    override suspend fun profile(uid: Long): UserProfile = profile()
}
