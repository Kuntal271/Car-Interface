package dev.kuntal.cockpit.source

import android.accessibilityservice.AccessibilityService
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Rect
import android.net.Uri
import android.provider.Settings
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityWindowInfo
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import dev.kuntal.cockpit.voice.core.ActFail
import dev.kuntal.cockpit.voice.core.Box
import dev.kuntal.cockpit.voice.core.ItemKind
import dev.kuntal.cockpit.voice.core.ScreenAct
import dev.kuntal.cockpit.voice.core.ScreenItem
import dev.kuntal.cockpit.voice.core.ScreenLook
import dev.kuntal.cockpit.voice.core.ScreenPrefs
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadow.api.Shadow
import org.robolectric.shadows.ShadowAccessibilityNodeInfo
import org.robolectric.shadows.ShadowAccessibilityService
import org.robolectric.shadows.ShadowAccessibilityWindowInfo

/**
 * The Android side of Meg's screen control (ADR-0016): [A11yNode] over real AccessibilityNodeInfo objects, a real node tree read into
 * a [ScreenLook], the [ScreenService] lifecycle and events, its global actions and windows, the Settings helpers, window types and
 * the screenshot JPEG. The rules themselves (what she may do, when, to what) are ScreenReader's and tested there with fake nodes.
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [30])
class ScreenServiceTest {
    private val ctx: Context get() = ApplicationProvider.getApplicationContext()

    /** Services this test connected: [ScreenService.hands] is static, so each is let go after the test, as Android would. */
    private val services = mutableListOf<ScreenService>()

    @After fun reset() {
        services.forEach { it.onDestroy() }
        ScreenService.prefs = { ScreenPrefs() }
    }

    // ---- 1. A11yNode over AccessibilityNodeInfo ------------------------------------------------------------------------------

    @Test fun everyPropertyMapsFromTheRealNode() {
        val parent = info("android.widget.FrameLayout")
        val n = info("android.widget.EditText", pkg = "com.whatsapp", text = "hi", box = Rect(10, 20, 300, 80)).apply {
            contentDescription = "Message"; hintText = "Type a message"; isShowingHintText = true
            isClickable = true; isEditable = true; isScrollable = true; isCheckable = true; isChecked = true
            isPassword = true; isSelected = true
        }
        shadowOf(parent).addChild(n)
        val a = A11yNode(n)
        assertEquals("com.whatsapp", a.pkg)
        assertEquals("android.widget.EditText", a.cls)
        assertEquals("hi", a.text)
        assertEquals("Message", a.desc)
        assertEquals("Type a message", a.hint)
        assertTrue(a.showingHint)
        assertEquals(Box(10, 20, 300, 80), a.box)
        assertTrue(a.visible && a.clickable && a.editable && a.scrollable && a.checkable && a.checked && a.password && a.selected)
        assertEquals("android.widget.FrameLayout", a.parent?.cls)
        assertTrue(a.children.isEmpty())
        assertEquals(listOf("android.widget.EditText"), A11yNode(parent).children.map { it.cls })
        assertNull(A11yNode(parent).parent)
    }

    @Test fun aBareNodeHasNoWordsAndNoFlags() {
        val a = A11yNode(AccessibilityNodeInfo.obtain())
        assertNull(a.pkg); assertNull(a.cls); assertNull(a.text); assertNull(a.desc); assertNull(a.hint)
        assertFalse(a.showingHint || a.visible || a.clickable || a.editable || a.scrollable || a.checkable || a.checked)
        assertFalse(a.password || a.selected)
        assertTrue(a.box.empty)
    }

    @Test fun clickIsTheNodesOwnClick() {
        val n = info("android.widget.Button")
        assertTrue(A11yNode(n).perform(NodeAction.CLICK))
        assertEquals(listOf(AccessibilityNodeInfo.ACTION_CLICK), shadowOf(n).performedActions)
    }

    @Test fun setTextCarriesTheTextAsTheSetTextArgument() {
        val n = info("android.widget.EditText")
        assertTrue(A11yNode(n).perform(NodeAction.SET_TEXT, "On my way 🚗 रास्ते में"))
        val (id, args) = shadowOf(n).performedActionsWithArgs.single().let { it.first to it.second }
        assertEquals(AccessibilityNodeInfo.ACTION_SET_TEXT, id)
        assertEquals("On my way 🚗 रास्ते में", args.getCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE).toString())
    }

    @Test fun setTextWithNoTextClearsTheField() {
        val n = info("android.widget.EditText")
        A11yNode(n).perform(NodeAction.SET_TEXT, null)
        val args = shadowOf(n).performedActionsWithArgs.single().second
        assertEquals("", args.getCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE).toString())
    }

    @Test fun imeEnterIsTheImeEnterAction() {
        val n = info("android.widget.EditText")
        assertTrue(A11yNode(n).perform(NodeAction.IME_ENTER))
        val id = shadowOf(n).performedActions.single()
        assertEquals(AccessibilityNodeInfo.AccessibilityAction.ACTION_IME_ENTER.id, id)
        assertEquals(android.R.id.accessibilityActionImeEnter, id)
    }

    @Test fun scrollsForwardAndBackward() {
        val n = info("androidx.recyclerview.widget.RecyclerView")
        A11yNode(n).perform(NodeAction.SCROLL_FORWARD)
        A11yNode(n).perform(NodeAction.SCROLL_BACKWARD)
        assertEquals(
            listOf(AccessibilityNodeInfo.ACTION_SCROLL_FORWARD, AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD),
            shadowOf(n).performedActions,
        )
    }

    @Test fun anActionTheAppRefusesIsFalse() {
        val n = info("android.widget.Button")
        shadowOf(n).setOnPerformActionListener { _, _ -> false }
        assertFalse(A11yNode(n).perform(NodeAction.CLICK))
        assertFalse(A11yNode(n).perform(NodeAction.SET_TEXT, "x"))
    }

    @Test fun aliveOnlyWhileRefreshableAndVisible() {
        val n = info("android.widget.Button")
        assertTrue(A11yNode(n).alive())
        n.isVisibleToUser = false
        assertFalse(A11yNode(n).alive())
        n.isVisibleToUser = true
        shadowOf(n).setRefreshReturnValue(false)
        assertFalse(A11yNode(n).alive())
    }

    // ---- 2. A real tree read into items -------------------------------------------------------------------------------------

    @Test fun aRealTreeReadsInOrderWithKindsValuesAndAHiddenPassword() {
        val (items, nodes) = ScreenItems.read(A11yNode(chatTree()), W, H)
        assertEquals(nodes.size, items.size)
        val expected = listOf(
            ScreenItem(0, ItemKind.TEXT, "Chats", Box(0, 0, 400, 60)),
            ScreenItem(1, ItemKind.BUTTON, "New chat", Box(1100, 0, 1280, 60), clickable = true),
            ScreenItem(2, ItemKind.FIELD, "Search", Box(0, 60, 1280, 120), value = null, clickable = true, editable = true),
            ScreenItem(3, ItemKind.FIELD, "", Box(0, 120, 1280, 180), clickable = true, editable = true, hidden = true),
            ScreenItem(4, ItemKind.SWITCH, "Wi-Fi", Box(0, 180, 640, 240), value = "on", clickable = true),
            ScreenItem(5, ItemKind.CHECKBOX, "Remember me", Box(640, 180, 1280, 240), value = "unchecked", clickable = true),
            ScreenItem(6, ItemKind.LIST, "", Box(0, 240, 1280, 700), scrollable = true),
            ScreenItem(7, ItemKind.BUTTON, "Arijit Singh · Tum Hi Ho", Box(0, 240, 1280, 340), clickable = true),
            ScreenItem(8, ItemKind.TEXT, "Arijit Singh", Box(0, 240, 640, 340)),
            ScreenItem(9, ItemKind.TEXT, "Tum Hi Ho", Box(640, 240, 1280, 340)),
            ScreenItem(10, ItemKind.IMAGE, "Album art", Box(0, 700, 100, 800)),
            ScreenItem(11, ItemKind.BUTTON, "Play", Box(100, 700, 200, 800), clickable = true),
            ScreenItem(12, ItemKind.FIELD, "Message", Box(200, 700, 1280, 800), value = "On my way", editable = true),
        )
        // The row (a clickable LinearLayout with no words of its own) is a button named by its children's words.
        assertEquals(expected, items)
        assertTrue(nodes[3].password)
        assertEquals("android.widget.EditText", nodes[12].cls)
    }

    @Test fun aClickableTableRowIsAButtonNotATab() {
        val row = info("android.widget.TableRow", text = "Storage", box = Rect(0, 0, 1280, 80)).apply { isClickable = true }
        assertEquals(ItemKind.BUTTON, ScreenItems.item(A11yNode(row))?.kind)
        assertEquals(ItemKind.TAB, ScreenItems.item(A11yNode(info("com.google.android.material.tabs.TabLayout\$TabView", text = "Home")))?.kind)
        assertEquals(ItemKind.TAB, ScreenItems.item(A11yNode(info("android.widget.TabWidget", text = "Tabs")))?.kind)
    }

    // ---- 3. The service: lifecycle, events, windows -------------------------------------------------------------------------

    @Test fun connectedServiceIsMegsHandsUntilUnbound() {
        val s = connect()
        val h = ScreenService.hands
        assertNotNull(h)
        assertTrue(h!!.ready)
        s.onUnbind(Intent())
        assertNull(ScreenService.hands)
        assertFalse(h.ready)
        assertNull(h.look())
    }

    @Test fun destroyedServiceLeavesNoHands() {
        val c = Robolectric.buildService(ScreenService::class.java).create()
        connected(c.get())
        assertNotNull(ScreenService.hands)
        c.destroy()
        assertNull(ScreenService.hands)
    }

    @Test fun anOldInstanceGoingAwayKeepsTheNewOnesHands() {
        val old = connect()
        connect()
        val now = ScreenService.hands
        old.onDestroy()
        assertSame(now, ScreenService.hands)
        assertTrue(now!!.ready)
    }

    @Test fun aClickSheDidNotMakeIsTheDriversTouch() {
        val s = connect()
        val h = ScreenService.hands!!
        assertFalse(h.touchedByDriver())
        s.onAccessibilityEvent(event(AccessibilityEvent.TYPE_VIEW_CLICKED))
        assertTrue(h.touchedByDriver())
        h.look()
        assertTrue("no app to look at: the touch still stands", h.touchedByDriver())
        shadow(s).setWindows(listOf(window(AccessibilityWindowInfo.TYPE_APPLICATION, layer = 1, root = chatTree())))
        assertNotNull(h.look())
        assertFalse(h.touchedByDriver())
        s.onAccessibilityEvent(event(AccessibilityEvent.TYPE_VIEW_SCROLLED))
        assertTrue(h.touchedByDriver())
    }

    @Test fun theClickOfHerOwnActIsNotATouch() {
        val s = connect()
        val h = ScreenService.hands!!
        assertNull(h.act(ScreenAct.Back, look()))
        s.onAccessibilityEvent(event(AccessibilityEvent.TYPE_VIEW_CLICKED))
        assertFalse(h.touchedByDriver())
    }

    @Test fun contentChangesAreNotTouches() {
        val s = connect()
        s.onAccessibilityEvent(event(AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED))
        s.onAccessibilityEvent(event(AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED))
        assertFalse(ScreenService.hands!!.touchedByDriver())
    }

    @Test fun eventsBeforeConnectingAreIgnored() {
        val s = Robolectric.buildService(ScreenService::class.java).create().get()
        s.onAccessibilityEvent(event(AccessibilityEvent.TYPE_VIEW_CLICKED))
        assertNull(ScreenService.hands)
    }

    @Test fun looksAtTheFrontAppPastCockpitsOwnWindows() {
        val s = connect()
        val own = window(AccessibilityWindowInfo.TYPE_APPLICATION, layer = 5, root = info("android.widget.TextView", pkg = ctx.packageName, text = "Meg"))
        val app = window(AccessibilityWindowInfo.TYPE_APPLICATION, layer = 1, root = chatTree())
        val ime = window(AccessibilityWindowInfo.TYPE_INPUT_METHOD, layer = 9, root = info("android.widget.Button", pkg = "com.google.android.inputmethod.latin", text = "q"))
        shadow(s).setWindows(listOf(app, own, ime))
        val look = ScreenService.hands!!.look()!!
        assertEquals("com.example.chat", look.pkg)
        assertEquals("com.example.chat", look.app)   // not installed here: its package stands for its name
        assertEquals(listOf("Chats", "New chat", "Search"), look.items.take(3).map { it.label })
        assertTrue(look.width > 0 && look.height > 0)
    }

    @Test fun aBlockedAppIsNeitherReadNorPictured() {
        val s = connect()
        shadow(s).setWindows(listOf(window(AccessibilityWindowInfo.TYPE_APPLICATION, layer = 1, root = chatTree())))
        ScreenService.prefs = { ScreenPrefs(blocked = setOf("com.example.chat")) }
        assertNull(ScreenService.hands!!.look())
        assertNull(ScreenService.hands!!.picture())
        assertEquals(ActFail.BLOCKED_APP, ScreenService.hands!!.act(ScreenAct.Back, look()))
        assertTrue(shadow(s).globalActionsPerformed.isEmpty())
    }

    @Test fun screenControlOffDoesNothing() {
        val s = connect()
        ScreenService.prefs = { ScreenPrefs(on = false) }
        assertEquals(ActFail.OFF, ScreenService.hands!!.act(ScreenAct.Home, look()))
        assertTrue(shadow(s).globalActionsPerformed.isEmpty())
    }

    @Test fun aTapWhereNoItemIsIsAGesture() {
        val s = connect()
        assertNull(ScreenService.hands!!.act(ScreenAct.TapAt(10, 10), look()))
        assertEquals(1, shadow(s).gesturesDispatched.size)
    }

    // ---- 4. Global actions ---------------------------------------------------------------------------------------------------

    @Test fun backAndHomeAreGlobalActions() {
        val s = connect()
        val h = ScreenService.hands!!
        assertNull(h.act(ScreenAct.Back, look()))
        assertNull(h.act(ScreenAct.Home, look()))
        assertEquals(listOf(AccessibilityService.GLOBAL_ACTION_BACK, AccessibilityService.GLOBAL_ACTION_HOME), shadow(s).globalActionsPerformed)
    }

    @Test fun launchingAnAppWithNoLauncherIntentIsRefused() {
        connect()
        assertEquals(ActFail.REFUSED, ScreenService.hands!!.act(ScreenAct.Launch("com.not.installed"), look()))
    }

    // ---- 5. Settings helpers -------------------------------------------------------------------------------------------------

    @Test fun enabledWhenOurComponentIsAmongTheEnabledServices() {
        val me = ctx.packageName
        listOf(
            "$me/.source.ScreenService",
            "$me/$me.source.ScreenService",
            "com.google.android.marvin.talkback/.TalkBackService:$me/.source.ScreenService",
            "com.a/.A:$me/$me.source.ScreenService:com.b/com.b.B",
        ).forEach { setting ->
            enabledServices(setting)
            assertTrue(setting, ScreenService.enabled(ctx))
        }
    }

    @Test fun notEnabledForAnotherAppOrNothing() {
        val me = ctx.packageName
        listOf(
            "", ":", "com.evil/$me.source.ScreenService", "$me/.source.MegService", "$me/.source.ScreenServiceX",
            "com.google.android.marvin.talkback/.TalkBackService", "garbage",
        ).forEach { setting ->
            enabledServices(setting)
            assertFalse(setting, ScreenService.enabled(ctx))
        }
        enabledServices(null)
        assertFalse(ScreenService.enabled(ctx))
    }

    @Test fun theDebugBuildHasTheService() {
        assertTrue(ScreenService.available(ctx))
    }

    @Test fun accessOpensAccessibilitySettingsAndFollowsTheSwitch() {
        val a = ScreenService.access(ctx)
        assertTrue(a.available)
        assertNull(a.openRestricted)
        assertFalse(a.enabled())
        enabledServices("${ctx.packageName}/.source.ScreenService")
        assertTrue(a.enabled())
        assertTrue(a.openSettings())
        val started = shadowOf(ctx as android.app.Application).nextStartedActivity
        assertEquals(Settings.ACTION_ACCESSIBILITY_SETTINGS, started.action)
        assertTrue(started.flags and Intent.FLAG_ACTIVITY_NEW_TASK != 0)
    }

    @Test fun nothingIsRestrictedOnAndroid11() {
        assertNull(ScreenService.restrictedIntent(ctx))
    }

    @Test @Config(sdk = [33]) fun android13OpensTheAppInfoPageForRestrictedSettings() {
        val i = ScreenService.restrictedIntent(ctx)!!
        assertEquals(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, i.action)
        assertEquals(Uri.fromParts("package", ctx.packageName, null), i.data)
        assertTrue(i.flags and Intent.FLAG_ACTIVITY_NEW_TASK != 0)
        assertTrue(ScreenService.access(ctx).openRestricted!!())
        assertEquals(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, shadowOf(ctx as android.app.Application).nextStartedActivity.action)
    }

    // ---- 6. Window types and the screenshot JPEG -----------------------------------------------------------------------------

    @Test fun everyWindowTypeMaps() {
        assertEquals(WindowType.APP, ScreenService.typeOf(AccessibilityWindowInfo.TYPE_APPLICATION))
        assertEquals(WindowType.SYSTEM, ScreenService.typeOf(AccessibilityWindowInfo.TYPE_SYSTEM))
        assertEquals(WindowType.INPUT_METHOD, ScreenService.typeOf(AccessibilityWindowInfo.TYPE_INPUT_METHOD))
        assertEquals(WindowType.OVERLAY, ScreenService.typeOf(AccessibilityWindowInfo.TYPE_ACCESSIBILITY_OVERLAY))
        assertEquals(WindowType.OTHER, ScreenService.typeOf(AccessibilityWindowInfo.TYPE_SPLIT_SCREEN_DIVIDER))
        assertEquals(WindowType.OTHER, ScreenService.typeOf(AccessibilityWindowInfo.TYPE_MAGNIFICATION_OVERLAY))
        assertEquals(WindowType.OTHER, ScreenService.typeOf(-1))
    }

    @Test @GraphicsMode(GraphicsMode.Mode.NATIVE) fun aBigScreenshotIsScaledToAJpeg() {
        val bytes = ScreenService.jpeg(Bitmap.createBitmap(2000, 1000, Bitmap.Config.ARGB_8888), 1024)
        assertArrayEquals(byteArrayOf(0xFF.toByte(), 0xD8.toByte()), bytes.copyOf(2))
        val back = BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
        assertEquals(1024, back.width)
        assertEquals(512, back.height)
        val tall = ScreenService.jpeg(Bitmap.createBitmap(1000, 2000, Bitmap.Config.ARGB_8888), 1024)
        BitmapFactory.decodeByteArray(tall, 0, tall.size).let { assertEquals(512, it.width); assertEquals(1024, it.height) }
    }

    @Test @GraphicsMode(GraphicsMode.Mode.NATIVE) fun aSmallScreenshotIsNotEnlarged() {
        val bytes = ScreenService.jpeg(Bitmap.createBitmap(300, 200, Bitmap.Config.ARGB_8888), 1024)
        assertArrayEquals(byteArrayOf(0xFF.toByte(), 0xD8.toByte()), bytes.copyOf(2))
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size).let { assertEquals(300, it.width); assertEquals(200, it.height) }
    }

    // ---- helpers -------------------------------------------------------------------------------------------------------------

    private fun info(
        cls: String,
        pkg: String = "com.example.chat",
        text: String? = null,
        box: Rect = Rect(0, 0, 100, 100),
    ): AccessibilityNodeInfo = AccessibilityNodeInfo.obtain().apply {
        className = cls; packageName = pkg; isVisibleToUser = true; setBoundsInScreen(box)
        text?.let { this.text = it }
    }

    private fun AccessibilityNodeInfo.add(vararg c: AccessibilityNodeInfo) = apply { c.forEach { shadowOf(this).addChild(it) } }

    /** A chat-like app screen: a title, a button, a search field showing its hint, a password, a switch, a list with a row, images. */
    private fun chatTree(): AccessibilityNodeInfo {
        val row = info("android.widget.LinearLayout", box = Rect(0, 240, 1280, 340)).apply { isClickable = true }.add(
            info("android.widget.TextView", text = "Arijit Singh", box = Rect(0, 240, 640, 340)),
            info("android.widget.TextView", text = "Tum Hi Ho", box = Rect(640, 240, 1280, 340)),
        )
        return info("android.widget.FrameLayout", box = Rect(0, 0, W, H)).add(
            info("android.widget.TextView", text = "Chats", box = Rect(0, 0, 400, 60)),
            info("android.widget.Button", text = "New chat", box = Rect(1100, 0, 1280, 60)).apply { isClickable = true },
            info("android.widget.EditText", text = "Search", box = Rect(0, 60, 1280, 120)).apply {
                hintText = "Search"; isShowingHintText = true; isEditable = true; isClickable = true
            },
            info("android.widget.EditText", text = "hunter2", box = Rect(0, 120, 1280, 180)).apply {
                contentDescription = "Password"; isPassword = true; isEditable = true; isClickable = true
            },
            info("android.widget.Switch", text = "Wi-Fi", box = Rect(0, 180, 640, 240)).apply { isCheckable = true; isChecked = true; isClickable = true },
            info("android.widget.CheckBox", text = "Remember me", box = Rect(640, 180, 1280, 240)).apply { isCheckable = true; isClickable = true },
            info("androidx.recyclerview.widget.RecyclerView", box = Rect(0, 240, 1280, 700)).apply { isScrollable = true }.add(row),
            info("android.widget.TextView", text = "Ghost", box = Rect(0, 600, 100, 650)).apply { isVisibleToUser = false },
            info("android.widget.ImageView", box = Rect(0, 700, 100, 800)).apply { contentDescription = "Album art" },
            info("android.widget.ImageView", box = Rect(100, 700, 200, 800)).apply { contentDescription = "Play"; isClickable = true },
            info("android.widget.EditText", text = "On my way", box = Rect(200, 700, 1280, 800)).apply { hintText = "Message"; isEditable = true },
        )
    }

    private fun window(type: Int, layer: Int, root: AccessibilityNodeInfo): AccessibilityWindowInfo =
        AccessibilityWindowInfo.obtain().also { w ->
            Shadow.extract<ShadowAccessibilityWindowInfo>(w).apply {
                setType(type); setLayer(layer); setRoot(root); setBoundsInScreen(Rect(0, 0, W, H))
            }
        }

    private fun look() = ScreenLook("com.example.chat", "Chat", emptyList(), W, H)

    private fun event(type: Int): AccessibilityEvent = AccessibilityEvent.obtain(type)

    private fun enabledServices(v: String?) {
        Settings.Secure.putString(ctx.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES, v)
    }

    private fun shadow(s: ScreenService): ShadowAccessibilityService = Shadow.extract(s)

    private fun connect(): ScreenService = connected(Robolectric.buildService(ScreenService::class.java).create().get())

    /** Android calls onServiceConnected once the driver's switch binds the service; it is protected, so the test calls it as Android does. */
    private fun connected(s: ScreenService): ScreenService = s.also {
        services += it
        ScreenService::class.java.getDeclaredMethod("onServiceConnected").apply { isAccessible = true }.invoke(it)
    }

    private companion object {
        const val W = 1280
        const val H = 800
    }
}
