package com.benix22.parrilla

data class Channel(
    val name: String,
    val group: String,
    val logo: String,
    val url: String,
    val added: Long = 0L,
    val season: Int = 0,
    val num: Int = 0,
    val dur: String = ""
)
