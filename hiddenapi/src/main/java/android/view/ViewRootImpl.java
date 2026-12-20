package android.view;

import android.graphics.Point;
import android.graphics.Rect;
import android.os.Bundle;
import android.view.accessibility.AccessibilityEvent;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

public class ViewRootImpl implements ViewParent {
    @Override
    public void bringChildToFront(View child) {

    }

    @Override
    public boolean canResolveLayoutDirection() {
        return false;
    }

    @Override
    public boolean canResolveTextAlignment() {
        return false;
    }

    @Override
    public boolean canResolveTextDirection() {
        return false;
    }

    @Override
    public void childDrawableStateChanged(@NonNull View child) {

    }

    @Override
    public void childHasTransientStateChanged(@NonNull View child, boolean hasTransientState) {

    }

    @Override
    public void clearChildFocus(View child) {

    }

    @Override
    public void createContextMenu(ContextMenu menu) {

    }

    @Override
    public View focusSearch(View v, int direction) {
        return null;
    }

    @Override
    public void focusableViewAvailable(View v) {

    }

    @Override
    public boolean getChildVisibleRect(View child, Rect r, Point offset) {
        return false;
    }

    @Override
    public int getLayoutDirection() {
        return 0;
    }

    @Override
    public ViewParent getParent() {
        return null;
    }

    @Override
    public ViewParent getParentForAccessibility() {
        return null;
    }

    @Override
    public int getTextAlignment() {
        return 0;
    }

    @Override
    public int getTextDirection() {
        return 0;
    }

    @Override
    public void invalidateChild(View child, Rect r) {

    }

    @Override
    public ViewParent invalidateChildInParent(int[] location, Rect r) {
        return null;
    }

    @Override
    public boolean isLayoutDirectionResolved() {
        return false;
    }

    @Override
    public boolean isLayoutRequested() {
        return false;
    }

    @Override
    public boolean isTextAlignmentResolved() {
        return false;
    }

    @Override
    public boolean isTextDirectionResolved() {
        return false;
    }

    @Override
    public View keyboardNavigationClusterSearch(View currentCluster, int direction) {
        return null;
    }

    @Override
    public void notifySubtreeAccessibilityStateChanged(@NonNull View child, @NonNull View source, int changeType) {

    }

    @Override
    public boolean onNestedFling(@NonNull View target, float velocityX, float velocityY, boolean consumed) {
        return false;
    }

    @Override
    public boolean onNestedPreFling(@NonNull View target, float velocityX, float velocityY) {
        return false;
    }

    @Override
    public boolean onNestedPrePerformAccessibilityAction(@NonNull View target, int action, @Nullable Bundle arguments) {
        return false;
    }

    @Override
    public void onNestedPreScroll(@NonNull View target, int dx, int dy, @NonNull int[] consumed) {

    }

    @Override
    public void onNestedScroll(@NonNull View target, int dxConsumed, int dyConsumed, int dxUnconsumed, int dyUnconsumed) {

    }

    @Override
    public void onNestedScrollAccepted(@NonNull View child, @NonNull View target, int nestedScrollAxes) {

    }

    @Override
    public boolean onStartNestedScroll(@NonNull View child, @NonNull View target, int nestedScrollAxes) {
        return false;
    }

    @Override
    public void onStopNestedScroll(@NonNull View target) {

    }

    @Override
    public void recomputeViewAttributes(View child) {

    }

    @Override
    public void requestChildFocus(View child, View focused) {

    }

    @Override
    public boolean requestChildRectangleOnScreen(@NonNull View child, Rect rectangle, boolean immediate) {
        return false;
    }

    @Override
    public void requestDisallowInterceptTouchEvent(boolean disallowIntercept) {

    }

    @Override
    public void requestFitSystemWindows() {

    }

    @Override
    public void requestLayout() {

    }

    @Override
    public boolean requestSendAccessibilityEvent(@NonNull View child, AccessibilityEvent event) {
        return false;
    }

    @Override
    public void requestTransparentRegion(View child) {

    }

    @Override
    public boolean showContextMenuForChild(View originalView) {
        return false;
    }

    @Override
    public boolean showContextMenuForChild(View originalView, float x, float y) {
        return false;
    }

    @Override
    public ActionMode startActionModeForChild(View originalView, ActionMode.Callback callback) {
        return null;
    }

    @Override
    public ActionMode startActionModeForChild(View originalView, ActionMode.Callback callback, int type) {
        return null;
    }
}
