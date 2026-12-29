package com.molidx.overlay

import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.savedstate.SavedStateRegistry
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner

/**
 * WindowManager 浮窗里 ComposeView 的生命周期宿主。
 *
 * 普通 Service 不是 LifecycleOwner；ComposeView 第一次组合时会沿 View 树查找
 * ViewTreeLifecycleOwner / SavedStateRegistryOwner，找不到就抛
 * "ViewTreeLifecycleOwner not found from ..."，而该异常发生在 addView 之后的组合阶段，
 * runCatching 捕获不到，整个浮窗服务随之崩溃（表现就是单击茉莉花后浮窗消失）。
 * 每个浮窗 ComposeView 各自绑定一个 OverlayLifecycleOwner，移除视图时销毁。
 */
class OverlayLifecycleOwner : LifecycleOwner, ViewModelStoreOwner, SavedStateRegistryOwner {
    private val lifecycleRegistry = LifecycleRegistry(this)
    private val store = ViewModelStore()
    private val savedStateController = SavedStateRegistryController.create(this)

    override val lifecycle: Lifecycle get() = lifecycleRegistry
    override val viewModelStore: ViewModelStore get() = store
    override val savedStateRegistry: SavedStateRegistry
        get() = savedStateController.savedStateRegistry

    init {
        savedStateController.performAttach()
        savedStateController.performRestore(null)
        lifecycleRegistry.currentState = Lifecycle.State.RESUMED
    }

    fun destroy() {
        lifecycleRegistry.currentState = Lifecycle.State.DESTROYED
        store.clear()
    }
}
