package dev.kuntal.cockpit.source

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.content.ActivityNotFoundException
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Path
import android.graphics.Point
import android.graphics.Rect
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Looper
import android.os.SystemClock
import android.view.Display
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityWindowInfo
import dev.kuntal.cockpit.voice.core.Box
import dev.kuntal.cockpit.voice.core.ScreenHands
import dev.kuntal.cockpit.voice.core.ScreenPrefs
import java.io.ByteArrayOutputStream
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executor
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Meg's hands on other apps (ADR-0016): the accessibility service that lets her read the app in front and operate it. Android
 * creates it once the driver switches it on (Settings > Accessibility > Cockpit), so Meg reaches it through [hands], set while it is
 * connected. Every rule (what she sees, what she may do, when the screen has settled, whose finger it was) is in [ScreenReader];
 * this file only binds it to Android. Not in the plain phone demo (src/demo removes it), as the notification listener.
 */
class ScreenService : AccessibilityService() {
    private var reader: ScreenReader? = null

    override fun onServiceConnected() {
        super.onServiceConnected()
        val r = ScreenReader(Hands(), own = setOf(packageName), prefs = { prefs() }, now = SystemClock::uptimeMillis, sleep = Thread::sleep)
        reader = r
        hands = r
    }

    override fun onAccessibilityEvent(e: AccessibilityEvent) {
        val r = reader ?: return
        when (e.eventType) {
            AccessibilityEvent.TYPE_VIEW_CLICKED, AccessibilityEvent.TYPE_VIEW_SCROLLED -> r.interacted()
            else -> r.changed()
        }
    }

    override fun onInterrupt() = Unit

    override fun onUnbind(intent: Intent?): Boolean { gone(); return super.onUnbind(intent) }

    override fun onDestroy() { gone(); super.onDestroy() }

    private fun gone() {
        if (hands === reader) hands = null
        reader = null
    }

    /** The service's windows, gestures and global actions, for [ScreenReader]. */
    private inner class Hands : ScreenDriver {
        override val connected: Boolean get() = reader != null

        override fun windows(): List<UiWindow> = try {
            windows.sortedByDescending { it.layer }.map { w ->
                val r = Rect().also(w::getBoundsInScreen)
                UiWindow(typeOf(w.type), w.root?.let(::A11yNode), Box(r.left, r.top, r.right, r.bottom), w.title?.toString())
            }
        } catch (_: SecurityException) { emptyList() }

        override fun gesture(s: Stroke): Boolean {
            val path = Path().apply { moveTo(s.x1.toFloat(), s.y1.toFloat()); lineTo(s.x2.toFloat(), s.y2.toFloat()) }
            val g = GestureDescription.Builder().addStroke(GestureDescription.StrokeDescription(path, 0, max(1L, s.ms))).build()
            // On the main thread nothing could answer the callback while it waits: started, and taken as done.
            if (Looper.myLooper() == Looper.getMainLooper()) return dispatchGesture(g, null, null)
            val done = CountDownLatch(1)
            val ok = AtomicBoolean(false)
            val cb = object : GestureResultCallback() {
                override fun onCompleted(d: GestureDescription?) { ok.set(true); done.countDown() }
                override fun onCancelled(d: GestureDescription?) { done.countDown() }
            }
            if (!dispatchGesture(g, cb, null)) return false
            return done.await(s.ms + GESTURE_GRACE_MS, TimeUnit.MILLISECONDS) && ok.get()
        }

        override fun back(): Boolean = performGlobalAction(GLOBAL_ACTION_BACK)
        override fun home(): Boolean = performGlobalAction(GLOBAL_ACTION_HOME)

        override fun launch(pkg: String): Boolean {
            val i = packageManager.getLaunchIntentForPackage(pkg) ?: return false
            return try { startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); true } catch (_: ActivityNotFoundException) { false }
        }

        override fun appName(pkg: String): String = try {
            packageManager.getApplicationLabel(packageManager.getApplicationInfo(pkg, 0)).toString()
        } catch (_: PackageManager.NameNotFoundException) { pkg }

        // The whole panel, bars included, as the windows' bounds are. Before Android 11 (the phone emulator only) the app's metrics.
        private val size: Point get() = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            getSystemService(WindowManager::class.java).maximumWindowMetrics.bounds.let { Point(it.width(), it.height()) }
        } else resources.displayMetrics.let { Point(it.widthPixels, it.heightPixels) }
        override val screenWidth: Int get() = size.x
        override val screenHeight: Int get() = size.y

        override fun picture(maxSide: Int): ByteArray? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) shot(maxSide) else null
    }

    /** A screenshot (API 30), scaled to [maxSide] and JPEG'd; null for a secure window, too soon after the last one, or a timeout. */
    @androidx.annotation.RequiresApi(Build.VERSION_CODES.R)
    private fun shot(maxSide: Int): ByteArray? {
        val out = AtomicReference<ByteArray?>(null)
        val done = CountDownLatch(1)
        val direct = Executor { it.run() }
        takeScreenshot(Display.DEFAULT_DISPLAY, direct, object : TakeScreenshotCallback {
            override fun onSuccess(s: ScreenshotResult) {
                try {
                    val hw = Bitmap.wrapHardwareBuffer(s.hardwareBuffer, s.colorSpace)
                    out.set(hw?.let { jpeg(it, maxSide) })
                } finally { s.hardwareBuffer.close(); done.countDown() }
            }
            override fun onFailure(code: Int) { done.countDown() }
        })
        done.await(SHOT_TIMEOUT_MS, TimeUnit.MILLISECONDS)
        return out.get()
    }

    companion object {
        /** Meg's hands while the service is connected; null when it is off (or in the plain phone demo, which has none). */
        @Volatile var hands: ScreenHands? = null
            private set

        /** The driver's choices, from Settings (the composition root sets it). Until it does: on, allowed while moving, nothing blocked. */
        @Volatile var prefs: () -> ScreenPrefs = { ScreenPrefs() }

        private const val GESTURE_GRACE_MS = 2_000L
        private const val SHOT_TIMEOUT_MS = 3_000L
        private const val JPEG_QUALITY = 70

        /** Switched on in Android's Accessibility settings (whether or not Android has connected it yet). */
        fun enabled(ctx: Context): Boolean {
            val me = ComponentName(ctx, ScreenService::class.java)
            val on = android.provider.Settings.Secure.getString(ctx.contentResolver, android.provider.Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES)
            return on.orEmpty().split(':').any { ComponentName.unflattenFromString(it) == me }
        }

        /** Whether this build has the service at all (the plain phone demo removes it from its manifest). */
        fun available(ctx: Context): Boolean = try {
            ctx.packageManager.getServiceInfo(ComponentName(ctx, ScreenService::class.java), 0); true
        } catch (_: PackageManager.NameNotFoundException) { false }

        /** What the Settings page needs, built by the composition root. A page that cannot be opened is a quiet no-op. */
        fun access(ctx: Context): dev.kuntal.cockpit.data.ScreenAccess {
            fun open(i: Intent) = try { ctx.startActivity(i); true } catch (_: ActivityNotFoundException) { false }
            return dev.kuntal.cockpit.data.ScreenAccess(
                available = available(ctx), enabled = { enabled(ctx) }, openSettings = { open(settingsIntent()) },
                openRestricted = restrictedIntent(ctx)?.let { i -> { open(i) } },
            )
        }

        /** Android's Accessibility settings, where the driver switches Cockpit on. */
        fun settingsIntent(): Intent = Intent(android.provider.Settings.ACTION_ACCESSIBILITY_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

        /**
         * Android 13+: a sideloaded app's accessibility switch is greyed out until "Allow restricted settings" is chosen in its App
         * info page (the three-dot menu there). Null before Android 13, where nothing is restricted.
         */
        fun restrictedIntent(ctx: Context): Intent? = if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) null
        else Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", ctx.packageName, null))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

        fun typeOf(type: Int): WindowType = when (type) {
            AccessibilityWindowInfo.TYPE_APPLICATION -> WindowType.APP
            AccessibilityWindowInfo.TYPE_SYSTEM -> WindowType.SYSTEM
            AccessibilityWindowInfo.TYPE_INPUT_METHOD -> WindowType.INPUT_METHOD
            AccessibilityWindowInfo.TYPE_ACCESSIBILITY_OVERLAY -> WindowType.OVERLAY
            else -> WindowType.OTHER
        }

        /** [b] scaled so its longer side is at most [maxSide], as a JPEG. */
        fun jpeg(b: Bitmap, maxSide: Int): ByteArray {
            val soft = if (b.config == Bitmap.Config.HARDWARE) b.copy(Bitmap.Config.ARGB_8888, false) else b
            val k = minOf(1f, maxSide.toFloat() / max(soft.width, soft.height))
            val scaled = if (k < 1f) Bitmap.createScaledBitmap(soft, (soft.width * k).roundToInt(), (soft.height * k).roundToInt(), true) else soft
            return ByteArrayOutputStream().also { scaled.compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY, it) }.toByteArray()
        }
    }
}

/** [UiNode] over Android's [AccessibilityNodeInfo]. */
class A11yNode(private val n: AccessibilityNodeInfo) : UiNode {
    override val pkg: String? get() = n.packageName?.toString()
    override val cls: String? get() = n.className?.toString()
    override val text: String? get() = n.text?.toString()
    override val desc: String? get() = n.contentDescription?.toString()
    override val hint: String? get() = n.hintText?.toString()
    override val showingHint: Boolean get() = n.isShowingHintText
    override val box: Box get() = Rect().also(n::getBoundsInScreen).let { Box(it.left, it.top, it.right, it.bottom) }
    override val visible: Boolean get() = n.isVisibleToUser
    override val clickable: Boolean get() = n.isClickable
    override val editable: Boolean get() = n.isEditable
    override val scrollable: Boolean get() = n.isScrollable
    override val checkable: Boolean get() = n.isCheckable
    override val checked: Boolean get() = n.isChecked
    override val password: Boolean get() = n.isPassword
    override val selected: Boolean get() = n.isSelected
    override val children: List<UiNode> by lazy { (0 until n.childCount).mapNotNull { n.getChild(it)?.let(::A11yNode) } }
    override val parent: UiNode? get() = n.parent?.let(::A11yNode)

    override fun alive(): Boolean = n.refresh() && n.isVisibleToUser

    override fun perform(action: NodeAction, text: String?): Boolean = when (action) {
        NodeAction.CLICK -> n.performAction(AccessibilityNodeInfo.ACTION_CLICK)
        NodeAction.SET_TEXT -> n.performAction(
            AccessibilityNodeInfo.ACTION_SET_TEXT,
            Bundle().apply { putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, text.orEmpty()) },
        )
        NodeAction.IME_ENTER -> Build.VERSION.SDK_INT >= Build.VERSION_CODES.R &&
            n.performAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_IME_ENTER.id)
        NodeAction.SCROLL_FORWARD -> n.performAction(AccessibilityNodeInfo.ACTION_SCROLL_FORWARD)
        NodeAction.SCROLL_BACKWARD -> n.performAction(AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD)
    }
}
