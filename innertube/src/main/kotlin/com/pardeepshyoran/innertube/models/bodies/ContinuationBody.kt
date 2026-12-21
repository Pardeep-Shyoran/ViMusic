package com.pardeepshyoran.innertube.models.bodies

import com.pardeepshyoran.innertube.models.Context
import kotlinx.serialization.Serializable

@Serializable
data class ContinuationBody(
    val context: Context = Context.DefaultWeb,
    val continuation: String,
)
