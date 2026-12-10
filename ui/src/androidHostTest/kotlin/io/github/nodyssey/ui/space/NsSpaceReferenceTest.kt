package io.github.nodyssey.ui.space

import androidx.compose.runtime.remember
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import io.github.nodyssey.data.FollowRepository
import io.github.nodyssey.data.FollowUser
import io.github.nodyssey.data.ProfileRepository
import io.github.nodyssey.data.SpaceComment
import io.github.nodyssey.data.SpacePage
import io.github.nodyssey.data.SpacePost
import io.github.nodyssey.data.UserProfile
import io.github.nodyssey.data.UserSpaceRepository
import io.github.nodyssey.data.score.NsField
import io.github.nodyssey.data.score.NsScalar
import io.github.nodyssey.data.score.NsScoreInput
import io.github.plaza.core.AppClock
import io.github.plaza.core.net.SiteError
import io.github.plaza.core.net.SiteException
import io.github.plaza.designsys.theme.PlazaTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w360dp-h900dp")
class NsSpaceReferenceTest {
    @get:Rule
    val compose = createComposeRule()

    @Test
    fun `space shows missing stars then clears the entire refused profile and genuinely retries to 78`() {
        val sample = NsField.entries.zip(listOf(360, 4, 3000, 20, 418, 1600).map { NsScalar.Numeric(it.toDouble()) }).toMap()
        val requests = mutableListOf<Long>()
        val profiles = object : ProfileRepository {
            override suspend fun profile(refresh: Boolean): UserProfile = error("Not self")

            override suspend fun profile(uid: Long): UserProfile {
                requests += uid
                if (requests.size == 2) throw SiteException(SiteError.Http(403))
                val readings = if (requests.size == 1) sample - NsField.STARS else sample
                return UserProfile(uid, "Synthetic space", "", nsInput = NsScoreInput(fields = readings))
            }
        }
        compose.setContent {
            PlazaTheme {
                val vm = remember { UserSpaceViewModel(17, false, profiles, EmptyNsSpace, NoNsFollow, AppClock { 0L }) }
                UserSpaceRoute(
                    viewModel = vm,
                    onBack = {},
                    onPostClick = { _, _ -> },
                    onMessage = { _, _ -> },
                    onEditProfile = {},
                    onOpenBrowser = {},
                    onSignIn = {},
                    onVerify = {},
                )
            }
        }
        compose.onNodeWithText("缺少星辰").assertExists()
        compose.onNodeWithText("稳定度 C", substring = true).assertDoesNotExist()
        compose.onNodeWithText("重试").performClick()
        compose.onNodeWithText("Synthetic space").assertDoesNotExist()
        compose.onNodeWithText("缺少星辰").assertDoesNotExist()
        compose.onNodeWithText("重试").performClick()
        compose.onNodeWithText("NS 参考分 78/100").assertExists()
        compose.onNodeWithText("为什么是 78？").performClick()
        compose.onNodeWithText("NodeSeek Pro Max", substring = true).assertExists()
        compose.runOnIdle { assertEquals(listOf(17L, 17L, 17L), requests) }
    }
}

private object EmptyNsSpace : UserSpaceRepository {
    override suspend fun topics(uid: Long, page: Int) = SpacePage<SpacePost>(emptyList(), page, false)

    override suspend fun comments(uid: Long, page: Int) = SpacePage<SpaceComment>(emptyList(), page, false)

    override suspend fun collections(page: Int) = SpacePage<SpacePost>(emptyList(), page, false)
}

private object NoNsFollow : FollowRepository {
    override suspend fun followers() = emptyList<FollowUser>()

    override suspend fun following() = emptyList<FollowUser>()

    override suspend fun follow(uid: Long): Unit = error("No follow writes")

    override suspend fun unfollow(uid: Long): Unit = error("No follow writes")
}
