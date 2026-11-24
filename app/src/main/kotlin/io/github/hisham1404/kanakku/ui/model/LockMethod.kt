package io.github.hisham1404.kanakku.ui.model

/** How this phone can prove that it is you, best first. It can change while Kanakku is open. */
enum class LockMethod {
    /** A fingerprint (or another strong enough biometric), with the screen lock as the fallback. */
    Fingerprint,

    /** Only the screen lock: a PIN, pattern or password. */
    ScreenLock,

    /** No screen lock is set, so nothing can prove it is you. */
    Unavailable,
}
