package dev.kuntal.cockpit.data

/**
 * The apps Meg never reads or touches when she operates the screen (ADR-0016): payment and banking apps by default, which the driver
 * can untick, plus, on the first run, any installed app whose name says bank, pay, UPI or wallet. Pure: the installed apps come in.
 */
object ScreenBlocking {
    /** A default entry: the package and the name the driver knows it by (for "block PhonePe" when it is not installed yet). */
    data class Known(val pkg: String, val name: String)

    /**
     * Payment and banking apps, each package checked against its Play Store listing (2026-12-17). HDFC's old com.snapwork.hdfc is
     * gone from the store; Kotak lists its old app beside 811, so both are here.
     */
    val DEFAULT: List<Known> = listOf(
        Known("com.google.android.apps.nbu.paisa.user", "Google Pay"),
        Known("com.phonepe.app", "PhonePe"),
        Known("net.one97.paytm", "Paytm"),
        Known("in.org.npci.upiapp", "BHIM"),
        Known("com.sbi.lotusintouch", "YONO SBI"),
        Known("com.csam.icici.bank.imobile", "iMobile Pay"),
        Known("com.hdfcbank.android.now", "HDFC Bank"),
        Known("com.hdfcbank.payzapp", "PayZapp"),
        Known("com.axis.mobile", "Axis Mobile"),
        Known("com.kotak811mobilebankingapp.instantsavingsupiscanandpayrecharge", "Kotak 811"),
        Known("com.msf.kbank.mobile", "Kotak Bank"),
        Known("com.google.android.apps.walletnfcrel", "Google Wallet"),
    )

    val DEFAULT_PKGS: Set<String> = DEFAULT.mapTo(LinkedHashSet()) { it.pkg }

    /** Words in an app's name that mark it as money: ticked on the first run. */
    private val MONEY_WORDS = listOf("bank", "pay", "upi", "wallet")

    /** At most this many blocked apps are stored: a hand-edited file with thousands is cut, not drawn on every visit. */
    const val MAX = 300

    /**
     * Money apps whose names do not say bank, pay, UPI or wallet (guard G-10), as whole words, so "Navi" is not "Navigation" and
     * "slice" is not "Sliced": lending, credit cards, investing and banks known by a short name.
     */
    private val MONEY_NAMES = Regex(
        "(?<![\\p{L}\\p{N}])(cred|mobikwik|groww|zerodha|kite|navi|slice|upstox|angel one|dhan|paisa|money|finance|fintech|loan|loans|" +
            "credit|credit card|invest|investing|stocks|trading|mutual funds?|demat|canara|bob world|yono|bhim|sbi|icici|hdfc|axis|kotak|" +
            "jupiter|fi money|indusind|idfc|airtel thanks|amazon pay|freecharge|lazypay|simpl|kreditbee|moneyview|bajaj finserv|" +
            "paypal|revolut|wise|venmo|cash app|zelle)(?![\\p{L}\\p{N}])",
    )

    fun looksLikeMoney(label: String): Boolean = label.lowercase().let { l -> MONEY_WORDS.any { it in l } || MONEY_NAMES.containsMatchIn(l) }

    /** What the first run's words caught before this list grew: an app these miss was never ticked, so it was never unticked either. */
    private fun oldMoney(label: String): Boolean = label.lowercase().let { l -> MONEY_WORDS.any { it in l } }

    /**
     * Money apps to tick now, after the first run (guard G-10): installed since the last look ([seen]: the packages looked at before),
     * or, the first time there is no [seen], those only the longer list knows. An app looked at before and unticked stays unticked.
     */
    fun later(installed: List<AppEntry>, own: String, seen: Set<String>?): Set<String> = installed
        .filter { it.pkg != own && looksLikeMoney(it.label) && (if (seen == null) !oldMoney(it.label) else it.pkg !in seen) }
        .mapTo(LinkedHashSet()) { it.pkg }

    /** The first run's list: the defaults and every installed app whose name looks like money (not this launcher). */
    fun firstRun(installed: List<AppEntry>, own: String = ""): Set<String> =
        DEFAULT_PKGS + installed.filter { it.pkg != own && looksLikeMoney(it.label) }.map { it.pkg }

    private val PACKAGE = Regex("^[A-Za-z][A-Za-z0-9_]*(\\.[A-Za-z][A-Za-z0-9_]*)+$")

    /** Only package names, at most [MAX]. */
    fun clean(pkgs: Set<String>): Set<String> = pkgs.asSequence().map { it.trim() }.filter { it.length <= MAX_PKG && PACKAGE.matches(it) }
        .take(MAX).toCollection(LinkedHashSet())

    fun parse(raw: String?): Set<String> = if (raw == null) DEFAULT_PKGS else clean(raw.split(',').toSet())
    fun text(pkgs: Set<String>): String = pkgs.joinToString(",")

    /** The name to say or show for [pkg]: the installed app's label, else the default list's name, else the package. */
    fun name(pkg: String, installed: List<AppEntry>): String =
        installed.firstOrNull { it.pkg == pkg }?.label ?: DEFAULT.firstOrNull { it.pkg == pkg }?.name ?: pkg

    private const val MAX_PKG = 255
}
