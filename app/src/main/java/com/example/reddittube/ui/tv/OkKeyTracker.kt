package com.lean.reddittube.ui.tv

enum class OkAction { None, OpenPanel, Tap }

/**
 * Tells a short OK press from a long one. Remotes differ: some repeat the key while held (repeatCount > 0),
 * others send one event flagged as a long press, so both count. A long press acts once, on the key down.
 */
class OkKeyTracker {
    private var longHandled = false

    fun onKey(isDown: Boolean, repeatCount: Int, isLongPress: Boolean): OkAction {
        if (isDown) {
            if (repeatCount == 0 && !isLongPress) { longHandled = false; return OkAction.None }
            if (longHandled) return OkAction.None
            longHandled = true
            return OkAction.OpenPanel
        }
        val action = if (longHandled) OkAction.None else OkAction.Tap
        longHandled = false
        return action
    }
}
