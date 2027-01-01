package com.mutx163.qingyu.pages.sync

import java.util.concurrent.CopyOnWriteArrayList

object CoupleDomainChanges {
    private val listeners = CopyOnWriteArrayList<() -> Unit>()
    fun observe(listener: () -> Unit): AutoCloseable {
        listeners.add(listener)
        return AutoCloseable { listeners.remove(listener) }
    }
    fun emit() { listeners.forEach { it() } }
}
