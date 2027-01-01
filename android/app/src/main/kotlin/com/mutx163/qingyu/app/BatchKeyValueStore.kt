package com.mutx163.qingyu.app

sealed interface StoredValue {
    data class Text(val value: String) : StoredValue
    data class Integer(val value: Long) : StoredValue
    data object Removed : StoredValue
}

interface BatchKeyValueStore {
    fun putBatch(values: Map<String, StoredValue>)
}
