package com.molidx.overlay;

import android.view.View;

import androidx.lifecycle.ViewTreeLifecycleOwner;
import androidx.lifecycle.ViewTreeViewModelStoreOwner;
import androidx.savedstate.ViewTreeSavedStateRegistryOwner;

/** Installs the Compose view-tree owners on an overlay view. */
final class OverlayOwnerHelper {
    private OverlayOwnerHelper() {}

    static void install(View view, OverlayLifecycleOwner owner) {
        ViewTreeLifecycleOwner.set(view, owner);
        ViewTreeViewModelStoreOwner.set(view, owner);
        ViewTreeSavedStateRegistryOwner.set(view, owner);
    }
}
