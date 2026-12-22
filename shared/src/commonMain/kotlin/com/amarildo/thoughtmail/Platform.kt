package com.amarildo.thoughtmail

interface Platform {
    val name: String
}

expect fun getPlatform(): Platform
