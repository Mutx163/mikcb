package com.mutx163.qingyu.core

data class TimetableProfileDraft(
    val id: String,
    val name: String,
    val sourceProfileId: String?,
    val settings: TimetableSettings,
)
