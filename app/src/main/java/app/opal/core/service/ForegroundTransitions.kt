package app.opal.core.service

/** Pure event filter: content events require focus, state events tolerate unavailable windows. */
class ForegroundTransitions {
    var current: String? = null
        private set

    fun reset() { current = null }

    fun accept(pkg: String?, focused: String?, contentEvent: Boolean,
               ignored: Set<String>, interactive: Boolean): Boolean {
        if (!interactive || pkg.isNullOrBlank() || pkg in ignored || pkg == current) return false
        if (focused != null && focused != pkg) return false
        if (contentEvent && focused != pkg) return false
        current = pkg
        return true
    }
}
