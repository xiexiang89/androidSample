package com.matt.blurTab

import android.graphics.Rect
import android.view.View
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat

/**
 * Keeps a focused text editor visible when the IME opens.
 *
 * Use this on a vertical scrolling container to scroll it, or on a non-scrolling
 * container to move that view up while the editor or optional bottom reference
 * would otherwise be covered. Use [onApplyInsets] for any other inset handling
 * on this view because this extension installs its insets listener.
 */
fun View.keepFocusedInputVisibleOnIme(
    extraSpacingPx: Int = 0,
    bottomReferenceView: View? = null,
    onApplyInsets: (View, WindowInsetsCompat) -> Unit = { _, _ -> }
) {
    val originalTranslationY = translationY
    var appliedTranslationY = 0f
    var imeVisible = false
    var imeBottom = 0

    ViewCompat.setOnApplyWindowInsetsListener(this) { view, insets ->
        imeVisible = insets.isVisible(WindowInsetsCompat.Type.ime())
        imeBottom = insets.getInsets(WindowInsetsCompat.Type.ime()).bottom
        onApplyInsets(view, insets)
        view.postOnAnimation {
            if (imeVisible) {
                appliedTranslationY = view.keepFocusedInputVisible(
                    extraSpacingPx,
                    imeBottom,
                    originalTranslationY,
                    appliedTranslationY,
                    bottomReferenceView
                )
            } else if (appliedTranslationY != 0f) {
                view.translationY = originalTranslationY
                appliedTranslationY = 0f
            }
        }
        insets
    }
}

private fun View.keepFocusedInputVisible(
    extraSpacingPx: Int,
    imeBottom: Int,
    originalTranslationY: Float,
    appliedTranslationY: Float,
    bottomReferenceView: View?
): Float {
    val focusedView = rootView.findFocus()
    if (focusedView == null || !focusedView.onCheckIsTextEditor() ||
        !focusedView.isDescendantOf(this)
    ) {
        translationY = originalTranslationY
        return 0f
    }

    val rootLocation = IntArray(2)
    rootView.getLocationOnScreen(rootLocation)
    val imeTop = rootLocation[1] + rootView.height - imeBottom
    val bottomLimit = imeTop - extraSpacingPx
    val visibleTarget = bottomReferenceView
        ?.takeIf { it.isDescendantOf(this) }
        ?: focusedView

    if (canScrollVertically(1)) {
        val focusedOverlap =
            focusedView.screenRect().bottom - bottomLimit
        if (focusedOverlap <= 0) return appliedTranslationY

        scrollBy(0, focusedOverlap.toInt())
        return appliedTranslationY
    }

    val overlap = maxOf(
        focusedView.screenRect().bottom,
        visibleTarget.screenRect().bottom
    ).toFloat() - appliedTranslationY - bottomLimit
    if (overlap <= 0) {
        translationY = originalTranslationY
        return 0f
    }
    val remainingOverlap = maxOf(0f, overlap)
    translationY = originalTranslationY - remainingOverlap
    return remainingOverlap
}

private fun View.screenRect(): Rect {
    val rect = Rect()
    getDrawingRect(rect)
    val location = IntArray(2)
    getLocationOnScreen(location)
    rect.offset(location[0], location[1])
    return rect
}

private fun View.isDescendantOf(ancestor: View): Boolean {
    var current = parent
    while (current is View) {
        if (current === ancestor) return true
        current = current.parent
    }
    return false
}
