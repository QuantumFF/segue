package com.quantumff.segue.core.model

/**
 * A published Segue release. [version] has no "v" prefix; [url] is its GitHub release page. [apk] is
 * null when the release has none, so it can't be installed from inside the app.
 */
data class AppRelease(val version: String, val url: String, val apk: ReleaseApk? = null)

/** A release's APK. [sha256] is in lowercase hex, or null when GitHub gives none. */
data class ReleaseApk(val url: String, val sizeBytes: Long, val sha256: String?)

/** How far installing a release from inside the app has got. */
sealed interface UpdateInstall {
    /** Nothing is being installed. Also after the user said no to Android's confirmation. */
    data object Idle : UpdateInstall

    data class Downloading(val release: AppRelease, val percent: Int) : UpdateInstall

    /** Downloaded: Android asks the user to confirm. Installing then ends the app. */
    data class Confirming(val release: AppRelease) : UpdateInstall

    data class Failed(val release: AppRelease, val reason: UpdateFailure) : UpdateInstall
}

enum class UpdateFailure {
    /** The APK didn't arrive whole. */
    Download,

    /** Android refused the APK, e.g. because this copy of Segue is signed with another key. */
    Install,
}
