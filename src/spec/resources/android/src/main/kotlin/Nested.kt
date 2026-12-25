package com.example.petstore.models

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** A model that holds a model with additional properties, as many documents have and the petstore has not. */
@Serializable
data class Nested(
    @SerialName("counters")
    val counters: Counters,
)
