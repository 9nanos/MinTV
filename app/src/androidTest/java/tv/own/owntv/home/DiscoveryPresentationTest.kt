package tv.own.owntv.home

import android.view.KeyEvent
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.platform.app.InstrumentationRegistry
import androidx.tv.material3.MaterialTheme
import java.io.File
import org.junit.Assert.*
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import tv.own.owntv.core.metadata.MetadataType
import tv.own.owntv.features.discovery.*
import tv.own.owntv.features.home.*
import tv.own.owntv.ui.theme.mpx

/** Production rows/navigation; synthetic available records, no decoder/provider/account access. */
class DiscoveryPresentationTest {
    @get:Rule val compose=createAndroidComposeRule<ComponentActivity>()
    @Before fun remoteMode(){InstrumentationRegistry.getInstrumentation().setInTouchMode(false)}
    private fun key(code:Int){InstrumentationRegistry.getInstrumentation().sendKeyDownUpSync(code);compose.waitForIdle()}
    private val cards=listOf(DiscoveryCard(77,101,"101:synthetic-a",MetadataType.MOVIE,"Synthetic available film",null,2025,100,8.2,setOf("Drama"),11),
        DiscoveryCard(78,101,"101:synthetic-b",MetadataType.MOVIE,"Synthetic second film",null,2024,200,7.8,setOf("Drama"),22))
    private fun screenshot(name:String){
        val app=InstrumentationRegistry.getInstrumentation().targetContext
        val dir=File(app.getExternalFilesDir(null),"v04-screenshots").apply{mkdirs()}
        File(dir,name).outputStream().use {assertTrue(InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot().compress(android.graphics.Bitmap.CompressFormat.PNG,100,it))}
    }
    @Test fun providerRowsKeepStableIdentityAndOkDoesNotAutoplayOnFocus(){
        var chosen:DiscoveryCard?=null
        compose.setContent {MaterialTheme {
            val first=remember{FocusRequester()}
            LazyColumn(Modifier.fillMaxSize().background(MinTvNavy).padding(24.dp),verticalArrangement=Arrangement.spacedBy(24.dp)) {
                item {DiscoveryPosterRow(DiscoveryRow(DiscoveryKind.TOP,cards),MetadataType.MOVIE,System.currentTimeMillis(),{chosen=it},first=Modifier.focusRequester(first).testTag("discovery-first"))}
                item {DiscoveryPosterRow(DiscoveryRow(DiscoveryKind.RECENT,cards.reversed()),MetadataType.MOVIE,null,{chosen=it})}
            }
            LaunchedEffect(Unit){withFrameNanos{};withFrameNanos{};first.requestSafely()}
        }}
        compose.onNodeWithTag("discovery-first").assertIsFocused();assertNull(chosen)
        compose.onAllNodesWithText("Synthetic available film").onFirst().assertIsDisplayed()
        screenshot("v05-discovery-production-rows-synthetic.png")
        key(KeyEvent.KEYCODE_DPAD_CENTER);assertEquals("101:synthetic-a",chosen!!.stableKey)
        key(KeyEvent.KEYCODE_DPAD_RIGHT);key(KeyEvent.KEYCODE_DPAD_CENTER);assertEquals(78L,chosen!!.id)
    }
    @Test fun discoveryArrivalKeepsFocusedAppsAndRemoteCanReachInsertedRows(){
        var insert:(()->Unit)?=null;var chosen:DiscoveryCard?=null
        compose.setContent {MaterialTheme {
            var arrival by remember{mutableStateOf(false)}
            insert={arrival=true}
            val navigation=rememberHomeDpadNavigation(remember{FocusRequester()},8,101)
            val list=rememberLazyListState()
            val indices=homeSectionIndices(listOf(true,true,false,true,arrival,false,true,true))
            LazyColumn(state=list,modifier=Modifier.fillMaxSize().then(homeDpadModifier(navigation,list,indices))) {
                item(key="hero"){HomeButton("Synthetic live",{},navigation.section(0))}
                item(key="favorite"){HomeButton("Synthetic favorite",{},navigation.section(1))}
                item(key="sport"){HomeSportsCard(true,{},navigation.section(3))}
                if(arrival)item(key="discovery"){DiscoveryPosterRow(DiscoveryRow(DiscoveryKind.TOP,cards),MetadataType.MOVIE,null,{chosen=it},first=navigation.section(4).testTag("inserted-row"))}
                item(key="twitch"){HomeButton("Synthetic Twitch",{},navigation.section(6))}
                item(key="apps"){HomeButton("Synthetic apps",{},navigation.section(7).testTag("stable-apps"))}
            }
            LaunchedEffect(Unit){list.scrollToItem(indices[7]);withFrameNanos{};withFrameNanos{};navigation.focus[7].requestSafely()}
        }}
        compose.onNodeWithTag("stable-apps").assertIsFocused()
        compose.runOnIdle{insert!!.invoke()}
        compose.onNodeWithTag("stable-apps").assertIsFocused();assertNull(chosen)
        key(KeyEvent.KEYCODE_DPAD_UP);key(KeyEvent.KEYCODE_DPAD_UP)
        compose.onNodeWithTag("inserted-row").assertIsFocused()
        key(KeyEvent.KEYCODE_DPAD_CENTER);assertEquals(77L,chosen!!.id)
    }
    @Test fun providerFolderFooterOpensTheExactCategoryWithRemoteWithoutAutoplay(){
        val folder=ProviderFolder(501,101,"movie:101:oscar","MOVIE: Oscar Movies","Synthetic source",0)
        var opened:ProviderFolder?=null;var selected:DiscoveryCard?=null
        compose.setContent {MaterialTheme {
            val first=remember{FocusRequester()}
            Column(Modifier.fillMaxSize().background(MinTvNavy).padding(24.dp)) {
                DiscoveryPosterRow(DiscoveryRow(DiscoveryKind.PROVIDER,cards.take(1),folder=folder),MetadataType.MOVIE,null,
                    {selected=it},first=Modifier.focusRequester(first).testTag("folder-first"),onFolder={opened=it})
            }
            LaunchedEffect(Unit){withFrameNanos{};withFrameNanos{};first.requestSafely()}
        }}
        compose.onNodeWithTag("folder-first").assertIsFocused();assertNull(selected);assertNull(opened)
        key(KeyEvent.KEYCODE_DPAD_RIGHT);key(KeyEvent.KEYCODE_DPAD_CENTER)
        assertEquals(folder,opened);assertNull(selected)
        screenshot("v06-provider-folder-synthetic.png")
    }
    @Test fun verifiedVariantPickerDoesNotAutoplayAndRemoteSelectsTheOriginalEntity(){
        var selected:DiscoveryCard?=null
        val film=cards.first().copy(name="Synthetic FHD",variants=listOf(cards.last().copy(name="Synthetic HD")))
        compose.setContent {MaterialTheme {ProviderVariantPicker(film,{selected=it},{},{})}}
        compose.onNodeWithText("Synthetic FHD").assertIsFocused();assertNull(selected)
        key(KeyEvent.KEYCODE_DPAD_DOWN);key(KeyEvent.KEYCODE_DPAD_CENTER)
        assertEquals(78L,selected!!.id);assertEquals("101:synthetic-b",selected!!.stableKey)
    }

    /** Sök → the film → the next film of the series: ▼ from Play reaches the series' posters, OK opens one. */
    @Test fun seriesOnTheFilmPageOpensTheNextFilmWithTheRemote(){
        var opened:tv.own.owntv.features.shell.components.MediaSeriesPart?=null;var played=false
        fun parts(current:Int)=listOf(
            tv.own.owntv.features.shell.components.MediaSeriesPart("Synthetic first",1962,null,have=true,seen=true,current=current==1,movieId=if(current==1)null else 41),
            tv.own.owntv.features.shell.components.MediaSeriesPart("Synthetic second",1963,null,have=true,seen=false,current=current==2,movieId=if(current==2)null else 42),
            tv.own.owntv.features.shell.components.MediaSeriesPart("Synthetic missing",1964,null,have=false,seen=false,current=false))
        val showing=androidx.compose.runtime.mutableIntStateOf(1)
        compose.setContent {MaterialTheme {
            val current=showing.intValue
            // Same window, new film: the way the film page swaps to another film of the series.
            tv.own.owntv.features.shell.components.MediaDetailsScreen(
                tv.own.owntv.features.shell.components.MediaDetailsUi(if(current==1)"Synthetic first" else "Synthetic second",
                    series=tv.own.owntv.features.shell.components.MediaSeriesUi("Synthetic",parts(current))),
                onExit={},onPlay={played=true},onOpenPart={opened=it;it.movieId?.let{id->showing.intValue=(id-40).toInt()}})
        }}
        compose.waitForIdle();Thread.sleep(300);compose.waitForIdle()
        val part=compose.onNodeWithTag("details-series-part-42")
        repeat(6){ if(runCatching{part.assertIsFocused()}.isFailure){key(KeyEvent.KEYCODE_DPAD_DOWN);Thread.sleep(150);compose.waitForIdle()} }
        part.assertIsFocused()
        key(KeyEvent.KEYCODE_DPAD_CENTER)
        assertEquals(42L,opened!!.movieId);assertFalse(played)
        // The second film's page starts over: Play has the focus, not the poster that went away.
        compose.waitForIdle();Thread.sleep(300);compose.waitForIdle()
        compose.onNodeWithTag("details-play").assertIsFocused()
        key(KeyEvent.KEYCODE_DPAD_CENTER)
        compose.waitForIdle()
        assertTrue(played)
    }

    /** Beta photos: without film data the pages were tall, empty plates. The owner reviews these captures too. */
    private fun noFilmDataCapture(name:String){
        compose.waitForIdle();Thread.sleep(300);compose.waitForIdle()
        val app=InstrumentationRegistry.getInstrumentation().targetContext
        val dir=File(app.getExternalFilesDir(null),"startup-screenshots").apply{mkdirs()}
        val shot=InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot()
        File(dir,"v010-no-film-data-$name-${shot.width}x${shot.height}.png").outputStream().use {assertTrue(shot.compress(android.graphics.Bitmap.CompressFormat.PNG,100,it))}
        shot.recycle()
    }

    /** A film with no backdrop, plot, series or cast: Play sits under the title, not at the foot of an empty page. */
    @Test fun filmPageWithoutFilmDataKeepsPlayUnderTheTitle(){
        var played=false
        compose.setContent {MaterialTheme {
            tv.own.owntv.features.shell.components.MediaDetailsScreen(
                tv.own.owntv.features.shell.components.MediaDetailsUi("Syntetisk film utan filmdata",metaLine="2024 · ★ 6,2"),
                onExit={},onPlay={played=true})
        }}
        compose.waitForIdle();Thread.sleep(300);compose.waitForIdle()
        val play=compose.onNodeWithTag("details-play")
        // The popup window may take focus a few frames late; the page asks again until Play holds it.
        runCatching{compose.waitUntil(2_000){runCatching{play.assertIsFocused()}.isSuccess}}
        play.assertIsFocused()
        val screen=InstrumentationRegistry.getInstrumentation().targetContext.resources.displayMetrics.heightPixels
        assertTrue("Play under the title",play.fetchSemanticsNode().boundsInWindow.top<screen/2f)
        noFilmDataCapture("details")
        key(KeyEvent.KEYCODE_DPAD_CENTER);assertTrue(played)
    }

    /** The Film tab without film data: a low featured card, no empty poster plate in the scene or the hero. */
    @Test fun filmTabWithoutFilmDataHasNoEmptyPlates(){
        val bare=cards.first().copy(name="Syntetisk film utan omslag")
        compose.setContent {MaterialTheme {
            Column(Modifier.fillMaxSize().background(MinTvNavy).padding(48.dp),verticalArrangement=Arrangement.spacedBy(24.dp)) {
                VodScene(bare,"Mina filmer")
                DiscoveryFeaturedHero(DiscoveryHero(bare),"Spela",{},{})
            }
        }}
        compose.onNodeWithTag("discovery-featured").assertHeightIsEqualTo(DISCOVERY_HERO_SPARSE.mpx)
        noFilmDataCapture("movies")
    }
}
